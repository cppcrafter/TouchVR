package ru.cardboard.hands;

import android.app.Activity;
import android.content.ContentValues;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.*;
import android.os.*;
import android.provider.MediaStore;
import android.view.Surface;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.function.Consumer;

/** Renders only our own scene, never the display or camera feed. */
final class VrMonoRecorder {
    interface FrameDrawer { void draw(int width,int height); }
    private static final int RECORDABLE=0x3142, FPS=30;
    private static final long FRAME_NS=1_000_000_000L/FPS;
    private final Activity activity;
    private final Consumer<String> status;
    private final HandlerThread thread=new HandlerThread("TouchVR mono video");
    private final Handler worker;
    private volatile Session current;
    private boolean destroyed;
    private final int[] framebuffer=new int[1], viewport=new int[4], configId=new int[1], count=new int[1];
    private final EGLConfig[] configs=new EGLConfig[1];

    VrMonoRecorder(Activity activity,Consumer<String> status) {
        this.activity=activity;
        this.status=status;
        thread.start();
        worker=new Handler(thread.getLooper());
    }
    static javax.microedition.khronos.egl.EGLConfig chooseConfig(
            javax.microedition.khronos.egl.EGL10 egl, javax.microedition.khronos.egl.EGLDisplay display) {
        javax.microedition.khronos.egl.EGLConfig[] result=new javax.microedition.khronos.egl.EGLConfig[1];
        int[] found=new int[1];
        int[] basic={0x3024,8,0x3023,8,0x3022,8,0x3025,16,0x3040,4|0x40,0x3033,4,0x3038};
        int[] capture=java.util.Arrays.copyOf(basic,basic.length+2);
        capture[basic.length-1]=RECORDABLE; capture[basic.length]=1; capture[basic.length+1]=0x3038;
        if(egl.eglChooseConfig(display,capture,result,1,found)&&found[0]>0)return result[0];
        if(egl.eglChooseConfig(display,basic,result,1,found)&&found[0]>0)return result[0];
        basic[9]=4;
        if(egl.eglChooseConfig(display,basic,result,1,found)&&found[0]>0)return result[0];
        throw new IllegalStateException("No compatible TouchVR EGL configuration");
    }
    boolean isRecording() {
        Session s=current;
        return s!=null && s.streaming && !s.stop;
    }
    void toggle() {
        if(destroyed)return;
        if(current!=null){stop();return;}
        Session s=new Session();
        current=s;
        worker.post(()->start(s));
    }
    void onPause(){stop();}
    void destroy(){
        destroyed=true;
        stop();
        thread.quitSafely();
    }
    void stop(){
        Session s=current;
        if(s==null||s.stop)return;
        s.stop=true;
        worker.post(()->finish(s,null));
    }
    private void report(String text) {
        activity.runOnUiThread(()->{if(!destroyed)status.accept(text);});
    }
    void captureFrame(FrameDrawer drawer) {
        Session s=current;
        long now=System.nanoTime();
        if(s==null||!s.streaming||s.stop||now<s.nextFrame)return;
        synchronized(s) {
            if(s.stop||s.input==null)return;
            android.opengl.EGLDisplay d=EGL14.eglGetCurrentDisplay();
            android.opengl.EGLContext ctx=EGL14.eglGetCurrentContext();
            android.opengl.EGLSurface oldDraw=EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW);
            android.opengl.EGLSurface oldRead=EGL14.eglGetCurrentSurface(EGL14.EGL_READ);
            if(d==EGL14.EGL_NO_DISPLAY||ctx==EGL14.EGL_NO_CONTEXT)return;
            if(s.eglSurface==null){
                if(!EGL14.eglQueryContext(d,ctx,EGL14.EGL_CONFIG_ID,configId,0)||
                   !EGL14.eglChooseConfig(d,new int[]{EGL14.EGL_CONFIG_ID,configId[0],EGL14.EGL_NONE},0,
                                      configs,0,1,count,0)||count[0]<1){
                    fail(s);return;
                }
                s.eglDisplay=d;
                s.eglSurface=EGL14.eglCreateWindowSurface(d,configs[0],s.input,new int[]{EGL14.EGL_NONE},0);
                if(s.eglSurface==null||s.eglSurface==EGL14.EGL_NO_SURFACE){fail(s);return;}
            }
            GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING,framebuffer,0);
            GLES30.glGetIntegerv(GLES30.GL_VIEWPORT,viewport,0);
            if(!EGL14.eglMakeCurrent(d,s.eglSurface,s.eglSurface,ctx)){fail(s);return;}
            boolean rendered=false;
            try {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0);
                GLES30.glViewport(0,0,s.width,s.height);
                drawer.draw(s.width,s.height);
                rendered=EGLExt.eglPresentationTimeANDROID(d,s.eglSurface,now)
                      && EGL14.eglSwapBuffers(d,s.eglSurface);
            } catch(RuntimeException e) {
                android.util.Log.w("TouchVR","Recording render failed",e);
            } finally {
                boolean restored=EGL14.eglMakeCurrent(d,oldDraw,oldRead,ctx);
                if(restored) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,framebuffer[0]);
                    GLES30.glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);
                }
                if(!rendered||!restored)fail(s);
            }
            if(s.nextFrame==0||now-s.nextFrame>FRAME_NS)s.nextFrame=now+FRAME_NS;
            else s.nextFrame+=FRAME_NS;
        }
    }
    private void fail(Session s){
        s.stop=true;
        worker.post(()->finish(s,"Recording failed"));
    }
    private static final class Session {
        volatile boolean stop, streaming;
        boolean closed, muxed, samples;
        int track,width,height;
        long nextFrame,firstPts=Long.MIN_VALUE,lastPts=-1,created;
        MediaCodec codec;
        MediaMuxer muxer;
        Surface input;
        android.opengl.EGLDisplay eglDisplay;
        android.opengl.EGLSurface eglSurface;
        Uri uri;
        ParcelFileDescriptor fd;
        File oldFile;
        final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    }

    private void start(Session s) {
        if(s.stop){finish(s,null);return;}
        try {
            try { prepareCodec(s,1280,720,4_000_000); }
            catch(Exception e) { releaseCodec(s);prepareCodec(s,640,360,1_400_000); }
            String name=new SimpleDateFormat("'TouchVR-'yyyyMMdd-HHmmss-SSS'.mp4'",Locale.ROOT).format(new Date());
            if(Build.VERSION.SDK_INT>=29){
                ContentValues values=new ContentValues();
                values.put(MediaStore.Video.Media.DISPLAY_NAME,name);
                values.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");
                values.put(MediaStore.Video.Media.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/TouchVR");
                values.put(MediaStore.Video.Media.IS_PENDING,1);
                s.uri=activity.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values);
                if(s.uri==null)throw new IllegalStateException("Cannot create recording");
                s.fd=activity.getContentResolver().openFileDescriptor(s.uri,"w");
                if(s.fd==null)throw new IllegalStateException("Cannot open recording");
                s.muxer=new MediaMuxer(s.fd.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            } else {
                File dir=activity.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
                if(dir==null)dir=new File(activity.getFilesDir(),"Movies");
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IllegalStateException("Cannot create Movies folder");
                s.oldFile=new File(dir,name);
                s.muxer=new MediaMuxer(s.oldFile.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            }
            if(s.stop){finish(s,null);return;}
            s.created=SystemClock.elapsedRealtime();
            s.streaming=true;
            report("Recording screen");
            drainTick(s);
        } catch(Exception error) {
            android.util.Log.w("TouchVR","Recording setup failed",error);
            finish(s,"Could not start screen recording");
        }
    }
    private void prepareCodec(Session s,int width,int height,int bitrate) throws java.io.IOException {
        s.width=width;s.height=height;
        MediaFormat format=MediaFormat.createVideoFormat("video/avc",width,height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE,bitrate);
        format.setInteger(MediaFormat.KEY_FRAME_RATE,FPS);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        s.codec=MediaCodec.createEncoderByType("video/avc");
        s.codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
        s.input=s.codec.createInputSurface();
        s.codec.start();
    }
    private void drainTick(Session s) {
        if(s.stop||s.closed)return;
        try {
            drain(s,0);
            if(SystemClock.elapsedRealtime()-s.created>=30*60_000L){finish(s,null);return;}
            worker.postDelayed(()->drainTick(s),12);
        } catch(RuntimeException e){finish(s,"Recording failed");}
    }
    private boolean drain(Session s,int timeoutUs) {
        for(int i=0;i<64;i++){
            int index=s.codec.dequeueOutputBuffer(s.info,timeoutUs);
            if(index==MediaCodec.INFO_TRY_AGAIN_LATER)return false;
            if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                s.track=s.muxer.addTrack(s.codec.getOutputFormat());
                s.muxer.start();s.muxed=true;
            }else if(index>=0){
                java.nio.ByteBuffer data=s.codec.getOutputBuffer(index);
                if(data!=null&&s.info.size>0&&s.muxed&&(s.info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                    data.position(s.info.offset);data.limit(s.info.offset+s.info.size);
                    if(s.firstPts==Long.MIN_VALUE)s.firstPts=s.info.presentationTimeUs;
                    s.info.presentationTimeUs=Math.max(s.lastPts+1,s.info.presentationTimeUs-s.firstPts);
                    s.lastPts=s.info.presentationTimeUs;
                    s.muxer.writeSampleData(s.track,data,s.info);s.samples=true;
                }
                boolean eos=(s.info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                s.codec.releaseOutputBuffer(index,false);
                if(eos)return true;
            }
        }
        return false;
    }
    private void releaseCodec(Session s){
        if(s.codec!=null){
            try{s.codec.stop();}catch(RuntimeException ignored){}
            try{s.codec.release();}catch(RuntimeException ignored){}
            s.codec=null;
        }
        if(s.input!=null){s.input.release();s.input=null;}
    }
    private void finish(Session s,String error) {
        if(s.closed)return;
        s.closed=true;s.stop=true;
        synchronized(s){
            if(s.eglSurface!=null&&s.eglSurface!=EGL14.EGL_NO_SURFACE)
                EGL14.eglDestroySurface(s.eglDisplay,s.eglSurface);
            s.eglSurface=null;
        }
        if(s.streaming&&s.codec!=null&&error==null)try{
            s.codec.signalEndOfInputStream();
            long until=SystemClock.elapsedRealtime()+1800;
            while(!drain(s,5_000)&&SystemClock.elapsedRealtime()<until){}
        }catch(RuntimeException e){error="Recording failed";}
        s.streaming=false;
        boolean saved=error==null&&s.samples;
        if(s.muxer!=null){
            if(s.muxed)try{s.muxer.stop();}catch(RuntimeException e){saved=false;}
            try{s.muxer.release();}catch(RuntimeException ignored){}
        }
        releaseCodec(s);
        if(s.fd!=null)try{s.fd.close();}catch(java.io.IOException ignored){}
        if(s.uri!=null)try{
            if(saved){
                ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.IS_PENDING,0);
                saved=activity.getContentResolver().update(s.uri,v,null,null)>0;
            }
            if(!saved)activity.getContentResolver().delete(s.uri,null,null);
        }catch(RuntimeException e){saved=false;}
        if(!saved&&s.oldFile!=null)s.oldFile.delete();
        if(current==s)current=null;
        report(error!=null?error:saved
              ? (s.oldFile==null?"Saved to Movies/TouchVR":"Saved to TouchVR app Movies folder")
              : "Recording was too short or not saved");
    }
}
