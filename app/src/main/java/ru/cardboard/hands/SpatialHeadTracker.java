package ru.cardboard.hands;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.Image;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/** Session-local sensor/vision tracker for the head only; owns neither camera nor GL. */
final class SpatialHeadTracker implements SensorEventListener,AutoCloseable {
    private static final int HISTORY=64;
    private static final long STALE=1_200_000_000L, IMAGE_INTERVAL=37_000_000L;
    private final SensorManager sensors;
    private final boolean positional;
    private final Sensor game,vector,gyro,linear;
    private final HandlerThread sensorThread=new HandlerThread("spatial_head",Process.THREAD_PRIORITY_DISPLAY);
    private final HandlerThread visionThread;
    private final Handler sensorHandler,visionHandler;
    private final Object lock=new Object();
    private final float[][] history=new float[HISTORY][16];
    private final long[] times=new long[HISTORY];
    private int count,last;
    private long angularAt,orientationAt,lastFrame;
    private float gx,gy,gz;
    private final float[] row=new float[16], landscape=new float[16], device=new float[16];
    private final float[] step=new float[16], gyroIntegrated=new float[16];
    private int displayRotation;
    private Sensor rotationSource;
    private volatile boolean closed, running;
    private final AtomicBoolean visionBusy=new AtomicBoolean();
    private final byte[] luma=new byte[VisualOdometry6Dof.W*VisualOdometry6Dof.H];
    private final VisualOdometry6Dof vo=new VisualOdometry6Dof();
    private final HeadMotion motion=new HeadMotion();
    private final float[] framePose=new float[16], visionDelta=new float[3];
    private volatile float[] currentHand;
    private int generation,visionGeneration=-1;
    private final Runnable watchdog=new Runnable(){
        @Override public void run(){
            if(closed||!running)return;
            if(SystemClock.elapsedRealtimeNanos()-orientationAt>STALE)bindSensors();
            sensorHandler.postDelayed(this,650);
        }
    };

    static boolean supported(SensorManager sm){
        return sm!=null&&(sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)!=null||
            sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)!=null||sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)!=null);
    }

    SpatialHeadTracker(SensorManager sensors,int rotation,boolean positional){
        this.sensors=sensors;this.positional=positional;displayRotation=rotation;
        game=sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        vector=sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        gyro=sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        linear=positional?sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION):null;
        Matrix.setIdentityM(device,0);motion.reset(device);
        sensorThread.start();sensorHandler=new Handler(sensorThread.getLooper());
        if(positional){
            visionThread=new HandlerThread("head_visual_odometry",Process.THREAD_PRIORITY_BACKGROUND);
            visionThread.start();visionHandler=new Handler(visionThread.getLooper());
        }else{visionThread=null;visionHandler=null;}
    }

    synchronized void resume(){
        if(closed||running)return;
        running=true;
        sensorHandler.post(()->{
            if(closed||!running)return;
            bindSensors();
            sensorHandler.removeCallbacks(watchdog);
            sensorHandler.postDelayed(watchdog,650);
        });
    }

    synchronized void suspend(){
        if(!running)return;
        running=false;
        sensors.unregisterListener(this);
        sensorHandler.removeCallbacksAndMessages(null);
        synchronized(lock){generation++;angularAt=0;gx=gy=gz=0;}
    }

    private boolean listen(Sensor sensor){
        return sensor!=null&&sensors.registerListener(this,sensor,SensorManager.SENSOR_DELAY_FASTEST,sensorHandler);
    }

    private synchronized void bindSensors(){
        if(closed||!running)return;
        sensors.unregisterListener(this);
        rotationSource=positional?(listen(game)?game:listen(vector)?vector:listen(gyro)?gyro:null)
            :(listen(vector)?vector:listen(game)?game:listen(gyro)?gyro:null);
        if(rotationSource!=gyro)listen(gyro);
        listen(linear);
        orientationAt=SystemClock.elapsedRealtimeNanos();
        synchronized(lock){angularAt=0;gx=gy=gz=0;}
    }

    boolean setDisplayRotation(int rotation){
        synchronized(lock){
            if(displayRotation==rotation)return false;
            displayRotation=rotation;count=0;angularAt=0;gx=gy=gz=0;
            generation++;motion.reset(device);
            return true;
        }
    }
    void setHand(float[] joints){currentHand=joints;}
    void recenter(float[] basis){
        synchronized(lock){generation++;motion.reset(basis);}
    }
    void resetCameraTrack(){
        currentHand=null;
        synchronized(lock){generation++;lastFrame=0;}
    }

    @Override public void onSensorChanged(SensorEvent e){
        if(closed||!running)return;
        synchronized(lock){
            int r=displayRotation;
            if(e.sensor==linear){
                if(count==0)return;
                float[] basis=history[last];
                float x=screenX(e.values[0],e.values[1],r),y=screenY(e.values[0],e.values[1],r),z=e.values[2];
                if(Float.isFinite(x)&&Float.isFinite(y)&&Float.isFinite(z))
                    motion.acceleration(basis[0]*x+basis[4]*y+basis[8]*z,basis[1]*x+basis[5]*y+basis[9]*z,
                        basis[2]*x+basis[6]*y+basis[10]*z,e.timestamp);
                return;
            }
            if(e.sensor==gyro){
                long prev=angularAt;
                gx=screenX(e.values[0],e.values[1],r);gy=screenY(e.values[0],e.values[1],r);gz=e.values[2];
                angularAt=e.timestamp;
                if(!Float.isFinite(gx)||!Float.isFinite(gy)||!Float.isFinite(gz)){gx=gy=gz=0;}
                if(rotationSource==gyro){
                    orientationAt=SystemClock.elapsedRealtimeNanos();
                    if(prev>0&&e.timestamp>prev&&e.timestamp-prev<100_000_000L){
                        float rx=e.values[0],ry=e.values[1],rz=e.values[2];
                        float len=(float)Math.sqrt(rx*rx+ry*ry+rz*rz);
                        if(Float.isFinite(len)&&len>.0001f){
                            Matrix.setRotateM(step,0,len*(e.timestamp-prev)*5.729578e-8f,rx,ry,rz);
                            Matrix.multiplyMM(gyroIntegrated,0,device,0,step,0);
                            System.arraycopy(gyroIntegrated,0,device,0,16);
                        }
                    }
                    Matrix.transposeM(row,0,device,0);record(e.timestamp,r);
                }
            }else if(e.sensor==rotationSource&&rotationSource!=null){
                orientationAt=SystemClock.elapsedRealtimeNanos();
                SensorManager.getRotationMatrixFromVector(row,e.values);
                record(e.timestamp,r);
            }
        }
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){}

    private void record(long at,int r){
        int x=SensorManager.AXIS_X,y=SensorManager.AXIS_Y;
        if(r==Surface.ROTATION_90){x=SensorManager.AXIS_Y;y=SensorManager.AXIS_MINUS_X;}
        else if(r==Surface.ROTATION_180){x=SensorManager.AXIS_MINUS_X;y=SensorManager.AXIS_MINUS_Y;}
        else if(r==Surface.ROTATION_270){x=SensorManager.AXIS_MINUS_Y;y=SensorManager.AXIS_X;}
        if(!SensorManager.remapCoordinateSystem(row,x,y,landscape))return;
        last=(last+1)%HISTORY;count=Math.min(HISTORY,count+1);
        Matrix.transposeM(history[last],0,landscape,0);times[last]=at;
    }
    private static float screenX(float x,float y,int r){
        return r==Surface.ROTATION_90?-y:r==Surface.ROTATION_270?y:r==Surface.ROTATION_180?-x:x;
    }
    private static float screenY(float x,float y,int r){
        return r==Surface.ROTATION_90?x:r==Surface.ROTATION_270?-x:r==Surface.ROTATION_180?-y:y;
    }

    boolean sample(float[] base,float[] predicted,float[] center,long now){
        synchronized(lock){
            if(closed||count==0)return false;
            System.arraycopy(history[last],0,base,0,16);
            System.arraycopy(base,0,predicted,0,16);
            if(positional&&angularAt>0&&Math.abs(now-angularAt)<45_000_000L){
                float speed=(float)Math.sqrt(gx*gx+gy*gy+gz*gz);
                if(speed>.0001f){
                    float angle=Math.min(.09f,.012f*speed);
                    Matrix.setRotateM(step,0,angle*57.29578f,gx,gy,gz);
                    Matrix.multiplyMM(predicted,0,base,0,step,0);
                }
            }
            motion.sample(center,now);
            return true;
        }
    }

    // Called from HandTracker while it owns the Image. Only 3600 Y samples are copied;
    // no Image/ByteBuffer reaches the worker, and a busy worker drops the new frame.
    void cameraFrame(Image image,int clockwise,float fx,float fy,int w,int h,boolean realtime){
        if(closed||!running||!positional||!visionBusy.compareAndSet(false,true))return;
        boolean enqueued=false;
        try{
            long now=SystemClock.elapsedRealtimeNanos();
            long time=realtime?image.getTimestamp():now;
            final int token;
            synchronized(lock){
                if(count==0||now-lastFrame<IMAGE_INTERVAL)return;
                int best=last;long gap=Long.MAX_VALUE;
                for(int i=0;i<count;i++){
                    int j=(last-i+HISTORY)%HISTORY;
                    long distance=Math.abs(times[j]-time);
                    if(distance<gap){best=j;gap=distance;}
                }
                if(gap>80_000_000L)return;
                System.arraycopy(history[best],0,framePose,0,16);
                lastFrame=now;token=generation;
            }
            Image.Plane p=image.getPlanes()[0];
            ByteBuffer y=p.getBuffer();
            int offset=y.position(),stride=p.getRowStride(),pixel=p.getPixelStride();
            for(int j=0;j<VisualOdometry6Dof.H;j++)for(int i=0;i<VisualOdometry6Dof.W;i++){
                int a=(2*i+1)*w/(2*VisualOdometry6Dof.W),b=(2*j+1)*h/(2*VisualOdometry6Dof.H);
                int sx=clockwise==90?b:clockwise==270?h-1-b:clockwise==180?w-1-a:a;
                int sy=clockwise==90?w-1-a:clockwise==270?a:clockwise==180?h-1-b:b;
                luma[j*VisualOdometry6Dof.W+i]=y.get(offset+sy*stride+sx*pixel);
            }
            float[] hand=currentHand;
            enqueued=visionHandler.post(()->{
                try {
                    if(closed)return;
                    if(visionGeneration!=token){vo.reset();visionGeneration=token;}
                    float mx=Float.NaN,my=Float.NaN,radius=0f;
                    if(hand!=null&&hand.length>=30){
                        float z=-.5f*(hand[2]+hand[29]);
                        if(z>.05f){
                            mx=.5f+.5f*(hand[0]+hand[27])*fx/(w*z);
                            my=.5f-.5f*(hand[1]+hand[28])*fy/(h*z);
                            float palm=(float)Math.hypot((hand[0]-hand[27])*fx/(w*z),(hand[1]-hand[28])*fy/(h*z));
                            radius=Math.max(.18f,Math.min(.5f,palm*1.65f));
                        }
                    }
                    int confidence=vo.update(luma,fx/w*VisualOdometry6Dof.W,fy/h*VisualOdometry6Dof.H,
                        framePose,time,mx,my,radius,visionDelta);
                    synchronized(lock){
                        if(!closed&&token==generation&&confidence>=5)motion.visual(visionDelta,confidence,now);
                    }
                }finally {visionBusy.set(false);}
            });
        }catch(RuntimeException ignored){/* A dropped camera frame must never interrupt hand tracking. */}
        finally {if(!enqueued)visionBusy.set(false);}
    }

    @Override public synchronized void close(){
        closed=true;running=false;
        sensors.unregisterListener(this);
        sensorHandler.removeCallbacksAndMessages(null);
        sensorThread.quitSafely();
        if(visionHandler!=null){visionHandler.removeCallbacksAndMessages(null);visionThread.quitSafely();}
    }
}
