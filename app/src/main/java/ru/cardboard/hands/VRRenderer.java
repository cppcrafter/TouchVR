package ru.cardboard.hands;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Single-context GLES 3.0 stereo view. Camera and sensor producers never call GL. */
public final class VRRenderer implements GLSurfaceView.Renderer {
    private static final float NEAR = .035f, FAR = 9f;
    private static final long MAX_HAND_AGE = 330_000_000L;
    private static final long ACTION_HAND_AGE = 175_000_000L, AIM_MEMORY_NS = 175_000_000L;
    private static final float PANEL_Z = -.27f;
    private static final int LIBRARY = 0, LAB = 1, BROWSER = 2, DRAWING = 3, CAMERA = 4, ENVIRONMENTS = 5, MODELS = 6;
    private static final String[][] LABELS = {
        {"Library","HandLab","‹ Library","Draw","Undo","Clear","Pinch OK to draw","Browser"},
        {"Библиотека","HandLab","‹ Назад","Рисовалка","Отмена","Очистить","Рисуй жестом OK","Браузер"},
        {"Biblioteca","HandLab","‹ Voltar","Desenhar","Desfazer","Limpar","Faça OK para desenhar","Navegador"},
        {"Pustaka","HandLab","‹ Kembali","Menggambar","Urungkan","Hapus","Cubit OK untuk menggambar","Peramban"}
    };
    private static final String[][] EXTRA_LABELS={
        {"Main menu","Record","Stop"},
        {"Главное меню","Запись","Стоп"},
        {"Menu principal","Gravar","Parar"},
        {"Menu utama","Rekam","Berhenti"}
    };
    private static final String[][] CAMERA_LABELS={
        {"Camera","Place camera","Player view","Spectator view","Aim at a free spot and select","Camera placed","16:9 video","Cancel"},
        {"Камера","Поставить","От игрока","Со штатива","Наведи в свободное место и нажми","Камера поставлена","Видео 16:9","Отмена"},
        {"Câmera","Posicionar","Do jogador","Da câmera","Aponte para um espaço livre","Câmera posicionada","Vídeo 16:9","Cancelar"},
        {"Kamera","Letakkan","Dari pemain","Dari kamera","Bidik tempat kosong dan pilih","Kamera ditempatkan","Video 16:9","Batal"}
    };
    private volatile Runnable exitLibrary, toggleRecording;
    private volatile boolean recording;
    public void setLibraryActions(Runnable exit,Runnable toggle){exitLibrary=exit;toggleRecording=toggle;}
    public void setRecording(boolean value){recording=value;}
    private volatile int localeIndex;
    public void setLanguage(String language) {
        localeIndex = "ru".equals(language) ? 1 : language!=null&&language.startsWith("pt") ? 2 : language!=null&&language.startsWith("id") ? 3 : 0;
    }
    private String language(){return localeIndex==1?"ru":localeIndex==2?"pt-BR":localeIndex==3?"id-ID":"en";}

    private static final String[][] SCENE_LABELS={
        {"Environments","Models","Original","Black Hole","Heaven","Red Gallery","Spawn ERROR","Clear","Floating models","Environments"},
        {"Окружения","Модели","Оригинал","Чёрная дыра","Рай","Красная арена","Создать ERROR","Убрать все","Парящие модели","Окружения"},
        {"Ambientes","Modelos","Original","Buraco Negro","Paraíso","Galeria Vermelha","Criar ERROR","Limpar","Modelos flutuantes","Ambientes"},
        {"Lingkungan","Model","Asli","Lubang Hitam","Surga","Galeri Merah","Buat ERROR","Bersihkan","Model melayang","Lingkungan"}
    };
    private static final int TEX_W = 512, TEX_H = 1924, ROW = 52;
    private static final String SOLID_VERT =
        "#version 300 es\n" +
        "layout(location=0) in vec3 p;layout(location=1) in vec3 n;layout(location=2) in vec3 instance;" +
        "uniform mat4 vp;uniform mat4 model;uniform int instanced;uniform int lit;out mediump float shade;" +
        "void main(){vec4 q=model*vec4(p,1.);if(instanced==1)q.xyz+=instance;" +
        "shade=lit==0?1.:.58+.42*max(dot(normalize(mat3(model)*n),vec3(.36,.80,.48)),0.);" +
        "gl_Position=vp*q;gl_PointSize=5.0;}";
    private static final String SOLID_FRAG =
        "#version 300 es\nprecision mediump float;in mediump float shade;uniform vec4 tint;out vec4 frag;" +
        "void main(){frag=vec4(tint.rgb*shade,tint.a);}";
    private static final String TEXT_VERT =
        "#version 300 es\nlayout(location=0) in vec3 p;uniform mat4 vp;uniform mat4 model;" +
        "uniform vec2 band;uniform vec2 cropX;out mediump vec2 uv;void main(){uv=vec2(mix(cropX.x,cropX.y,p.x+.5),mix(band.y,band.x,p.y+.5));" +
        "gl_Position=vp*model*vec4(p,1.);}";
    private static final String TEXT_FRAG =
        "#version 300 es\nprecision mediump float;uniform sampler2D atlas;in mediump vec2 uv;out vec4 frag;" +
        "void main(){frag=texture(atlas,uv);}";

    // These buffers and matrices are all owned by the render thread.
    private final float[] relative = new float[16], referenceInv = new float[16];
    private final float[] view = new float[16], projection = new float[16], vp = new float[16];
    private final float[] model = new float[16], identity = new float[16];
    private final float[] smoothHand = new float[63], smoothedCamera = new float[63];
    private final FloatBuffer handVerts=floats(VrSkeleton.VERTICES*6);
    private final VrGesture gesture=new VrGesture();
    private final PinchContact contact=new PinchContact();
    private final float[] contactWorld=new float[3], indexWorld=new float[3];
    private final FloatingErrors errors=new FloatingErrors();
    private final SpectatorCamera spectator=new SpectatorCamera();
    private final VrAvatar avatar=new VrAvatar();
    private boolean cameraPlacement,useSpectator;
    private volatile VrMonoRecorder sceneRecorder;
    void setSceneRecorder(VrMonoRecorder recorder){sceneRecorder=recorder;}
    private final VrMonoRecorder.FrameDrawer recordingFrame=this::drawRecordingFrame;
    private final VrAvatar.Sink avatarSink=(pose,isSphere,sx,sy,sz,r,g,b)->{
        System.arraycopy(pose,0,model,0,16);
        Matrix.scaleM(model,0,sx,sy,sz);
        draw(isSphere?this.sphere:this.cube,model,r,g,b,1f,true,false);
    };
    private final ObjectPinch objectPinch=new ObjectPinch();
    private final float[] gripLandmarks=new float[63];
    private final float[] sky=new float[3];
    private int environment;
    private java.util.function.IntConsumer environmentListener;
    public void setEnvironment(int value){environment=Math.max(0,Math.min(3,value));}
    public void setEnvironmentListener(java.util.function.IntConsumer listener){environmentListener=listener;}
    private final VrEnvironments.Sink world=new VrEnvironments.Sink(){
        public void box(float x,float y,float z,float sx,float sy,float sz,float yaw,float r,float g,float b){
            transform(x,y,z,sx,sy,sz);
            // Rotation is applied before nonuniform scaling.
            if(yaw!=0f){Matrix.setIdentityM(model,0);Matrix.translateM(model,0,x,y,z);
                Matrix.rotateM(model,0,(float)Math.toDegrees(yaw),0,1,0);Matrix.scaleM(model,0,sx,sy,sz);}
            draw(cube,model,r,g,b,1f,true,false);
        }
        public void sphere(float x,float y,float z,float sx,float sy,float sz,float r,float g,float b){
            transform(x,y,z,sx,sy,sz);draw(sphere,model,r,g,b,1f,true,false);
        }
    };
    private final VrDrawing drawing=new VrDrawing();
    private boolean drawingWithPinch;
    private final FloatBuffer paintVertices=floats(4096*6*6);
    private int paintVertexCount, lastDrawingCount=-1;
    private float lastPaintScale;
    
    private float pressProgress, uiScale=1f;
    private float pointerX,pointerY,aimX,aimY;
    private final float[] pointerRay = new float[2];
    private boolean actionHand, cursorVisible, aimLocked;
    private float[] panelPose;
    private final float[] composedV = new float[16];
    private final float[][] windowPoses=new float[7][16];
    private final boolean[] windowPlaced=new boolean[7];
    private final WindowDragControl windowDrag=new WindowDragControl();
    private boolean windowWasDown;
    private long stableAt;
    private int stableTarget=-1;

    private void selectWindowPose(){
        panelPose=windowPoses[mode];
        if(!windowPlaced[mode]){
            VRSpatial.anchorPanel(panelPose,relative);
            windowPlaced[mode]=true;
        }
        windowDrag.reset();windowWasDown=false;
    }
    private final OneEuroHand smoother = new OneEuroHand();
    private volatile TrackingTuning tuning = TrackingTuning.DEFAULT;
    private long filterSample, lastObservation, okSince, lastAim;
    private boolean okLatched;
    private final AtomicBoolean recenterRequested = new AtomicBoolean(), handResetRequested = new AtomicBoolean();
    private final SimplePhysicsEngine physics=new SimplePhysicsEngine();
    private boolean tableMode(){return mode==LAB;}
    private boolean tableInteractive(){return mode==LAB;}
    private final float ipd;
    private volatile HeadPose head;
    private volatile Hand hand;
    private Hand gestureHand;
    private static final class Card {
        final float x,y,z;final long at=System.nanoTime();
        Card(float x,float y,float z){this.x=x;this.y=y;this.z=z;}
    }
    private volatile Card card;
    private Card lastCard;
    private float markerX,markerY,markerZ,aimWorldX,aimWorldY,aimWorldZ;
    private volatile int inputMode=VrInput.HAND;
    private volatile boolean gamepadSelect;
    private final AtomicBoolean padPress=new AtomicBoolean(),padBack=new AtomicBoolean();
    private final VrInput input=new VrInput();
    public void setInputMode(int mode){inputMode=mode==VrInput.MARKER?VrInput.MARKER:VrInput.HAND;}
    public void setMarker(float x,float y,float z){
        if(Float.isFinite(x)&&Float.isFinite(y)&&Float.isFinite(z)&&z<-.04f)card=new Card(x,y,z);
        else clearMarker();
    }
    public void clearMarker(){card=null;}
    public void setGamepadSelect(boolean value){if(value&&!gamepadSelect)padPress.set(true);gamepadSelect=value;}
    public void gamepadBack(){padBack.set(true);}
    private boolean markerStepLast;
    private boolean selecting(){return input.pad||(input.source==VrInput.HAND&&gesture.isDown());}
    private void updateInput(long now){
        Card seen=card;
        boolean fresh=seen!=null&&now-seen.at<170_000_000L;
        final boolean pressed=padPress.getAndSet(false)|gamepadSelect;
        input.update(inputMode,actionHand,fresh,pressed);
        if(input.changed){
            errors.release();objectPinch.reset();lastErrorHandDown=false;windowDrag.reset();windowWasDown=false;
            resetAim();contact.reset();gesture.cancelUntilRelease();drawing.end();drawingWithPinch=false;
            okLatched=false;browserPose.release();physics.cancelInput();markerStepLast=false;
        }
        if(input.source!=VrInput.MARKER){
            lastCard=null;
            aimWorldX=indexWorld[0];aimWorldY=indexWorld[1];aimWorldZ=indexWorld[2];
            return;
        }
        if(seen!=lastCard){
            if(lastCard==null||seen.at-lastCard.at>140_000_000L){markerX=seen.x;markerY=seen.y;markerZ=seen.z;}
            else{
                markerX+=.8f*(seen.x-markerX);markerY+=.8f*(seen.y-markerY);markerZ+=.75f*(seen.z-markerZ);
            }
            lastCard=seen;
        }
        aimWorldX=relative[0]*markerX+relative[4]*markerY+relative[8]*markerZ+relative[12];
        aimWorldY=relative[1]*markerX+relative[5]*markerY+relative[9]*markerZ+relative[13];
        aimWorldZ=relative[2]*markerX+relative[6]*markerY+relative[10]*markerZ+relative[14];
    }

    private boolean referenceSet, haveHand, hover;
    private long frameAt, noHandSince;
    private int width, height, mode = LIBRARY;
    private volatile boolean phoneMode;
    private final PhoneViewport phoneViewport = new PhoneViewport();

    /** Use one centered 16:9 camera when the user is not wearing a viewer. */
    public void setPhoneMode(boolean enabled) { phoneMode = enabled; }
    private int solid, text, vpLoc, modelLoc, tintLoc, instanceLoc, litLoc;
    private int textVpLoc, textModelLoc, bandLoc, cropLoc, texture, paintVbo;
    private Mesh paintMesh;
    private Mesh cube, sphere, plane, grid, handSolid, rounded, errorMesh;
    private volatile float displayWidthMm, fovDegrees=66f;
    private boolean ready;

    private static final class HeadPose {
        final float[] rotation;
        HeadPose(float[] rotation) {
            this.rotation=Arrays.copyOf(rotation,16);
            // A pose setter can also be handed a matrix containing translation.
            this.rotation[3]=this.rotation[7]=this.rotation[11]=0;
            this.rotation[12]=this.rotation[13]=this.rotation[14]=0;
            this.rotation[15]=1;
        }
    }
    private static final class Hand {
        final float[] xyz; final long at;
        Hand(float[] xyz) { this.xyz = xyz; at = System.nanoTime(); }
    }
    private static final class Mesh {
        final int vao, vbo, vertices, primitive;
        Mesh(int vao, int vbo, int vertices, int primitive) {
            this.vao = vao; this.vbo = vbo; this.vertices = vertices; this.primitive = primitive;
        }
    }

    public VRRenderer(float ipdMeters) {
        ipd = Math.max(.050f, Math.min(.080f, Float.isFinite(ipdMeters) ? ipdMeters : .064f));
        Matrix.setIdentityM(identity, 0);
        Matrix.setIdentityM(relative, 0);
        selectWindowPose();
        Matrix.setIdentityM(referenceInv, 0);
    }
    /** Column-major matrix taking the landscape-aligned device into sensor world. */
    public void setHead(float[] orientation) {
        if(orientation==null||orientation.length<16)return;
        for(int i=0;i<12;i++)if(!Float.isFinite(orientation[i]))return;
        head=new HeadPose(orientation);
    }
    /** Camera-local coordinates in meters, +X right, +Y up, -Z forward. */
    public void setHand(float[] xyz) {
        if (xyz == null || xyz.length != 63) { hand = null; return; }
        for (float v : xyz) if (!Float.isFinite(v)) { hand = null; return; }
        hand = new Hand(xyz.clone());
    }
    /** Optional, landscape physical width. Invalid/synthetic DPI falls back to centered viewports. */
    public void setDisplayWidthMm(float widthMm) {
        displayWidthMm = Float.isFinite(widthMm) && widthMm >= 95f && widthMm <= 240f ? widthMm : 0f;
    }
    public void setTuning(TrackingTuning tuning) {this.tuning = tuning == null ? TrackingTuning.DEFAULT : tuning;}
    public void setFovDegrees(float degrees) {
        fovDegrees=Float.isFinite(degrees)?Math.max(45f,Math.min(100f,degrees)):66f;
    }
    public void recenter() { recenterRequested.set(true); }
    /** Clear filtering history only when the caller explicitly changes camera/calibration. */
    public void resetHandTracking() { hand=null;handResetRequested.set(true); }

    @Override public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        // GLSurfaceView re-enters here on context loss; rebuild all GPU-owned resources.
        ready = false;
        GLES30.glClearColor(.49f,.58f,.65f,1f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthFunc(GLES30.GL_LEQUAL);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        solid = program(SOLID_VERT, SOLID_FRAG);
        text = program(TEXT_VERT, TEXT_FRAG);
        vpLoc = GLES30.glGetUniformLocation(solid, "vp");
        modelLoc = GLES30.glGetUniformLocation(solid, "model");
        tintLoc = GLES30.glGetUniformLocation(solid, "tint");
        instanceLoc = GLES30.glGetUniformLocation(solid, "instanced");
        litLoc = GLES30.glGetUniformLocation(solid, "lit");
        textVpLoc = GLES30.glGetUniformLocation(text, "vp");
        textModelLoc = GLES30.glGetUniformLocation(text, "model");
        bandLoc = GLES30.glGetUniformLocation(text, "band");
        cropLoc = GLES30.glGetUniformLocation(text, "cropX");
        cube = mesh(cubeData(), GLES30.GL_TRIANGLES, GLES30.GL_STATIC_DRAW);
        sphere = mesh(sphereData(), GLES30.GL_TRIANGLES, GLES30.GL_STATIC_DRAW);
        errorMesh=mesh(ErrorMesh.vertices(),GLES30.GL_TRIANGLES,GLES30.GL_STATIC_DRAW);
        plane = mesh(new float[]{
            -.5f,-.5f,0,0,0,1, .5f,-.5f,0,0,0,1, -.5f,.5f,0,0,0,1,
            -.5f,.5f,0,0,0,1, .5f,-.5f,0,0,0,1, .5f,.5f,0,0,0,1
        }, GLES30.GL_TRIANGLES, GLES30.GL_STATIC_DRAW);
        grid = mesh(gridData(), GLES30.GL_LINES, GLES30.GL_STATIC_DRAW);
        rounded = mesh(roundedData(), GLES30.GL_TRIANGLES, GLES30.GL_STATIC_DRAW);
        handSolid=mesh(new float[VrSkeleton.VERTICES*6],GLES30.GL_LINES,GLES30.GL_DYNAMIC_DRAW);
        paintMesh=mesh(new float[4096*6*6],GLES30.GL_TRIANGLES,GLES30.GL_DYNAMIC_DRAW);
        paintVbo=paintMesh.vbo;lastDrawingCount=-1;
        texture = buildAtlas(localeIndex);
        int[] bt=new int[1];GLES30.glGenTextures(1,bt,0);browserTexture=bt[0];browserRevision=0;
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,browserTexture);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glUseProgram(text);
        GLES30.glUniform1i(GLES30.glGetUniformLocation(text, "atlas"), 0);
        frameAt = 0;
        ready = true;
    }
    @Override public void onSurfaceChanged(GL10 unused, int w, int h) {
        width = w;
        height = h;
        phoneViewport.fit(w, h);
    }

    @Override public void onDrawFrame(GL10 unused) {
        if (!ready || width < 2 || height < 1) return;
        long now = System.nanoTime();
        float dt = frameAt == 0 ? 1f / 60f : Math.min(.050f, Math.max(0f, (now - frameAt) * 1e-9f));
        frameAt = now;
        updateOrientation();
        updateHand(now);
        updateInput(now);
        if(padBack.getAndSet(false)&&mode!=LIBRARY){
            if(mode==BROWSER&&browser!=null)browser.show(false);
            mode=LIBRARY;cameraPlacement=false;input.inhibit();physics.cancelInput();markerStepLast=false;drawing.end();
            contact.reset();gesture.cancelUntilRelease();errors.release();
            selectWindowPose();resetAim();
        }
        final boolean mono = phoneMode;
        uiScale=VRSpatial.panelScale(PANEL_Z,fovDegrees,mono?phoneViewport.aspect():(width*.5f)/height);
        updatePointer(now);
        if (tableInteractive()) {
            boolean alreadyHeld=physics.heldIndex()>=0;
            if(input.source==VrInput.MARKER || (input.source==VrInput.HAND && (input.pad||markerStepLast))){
                physics.stepMarker(dt,aimWorldX,aimWorldY,aimWorldZ,relative[12],relative[13],relative[14],
                    input.pad&&(alreadyHeld||pointed<0),input.edge&&pointed<0);
                markerStepLast=input.pad;
            }else if(input.source==VrInput.NONE)physics.step(dt,null);
            else physics.stepHandPinch(dt,actionHand?smoothHand:null,
                gesture.isDown()&&contact.owner()==PinchContact.OBJECT);
        }
        pulseClick(now);
        if(mode==DRAWING&&(lastDrawingCount!=drawing.count()||selecting()||lastPaintScale!=uiScale)) uploadDrawing();
        final int buffers = GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT;
        boolean bars = mono && (phoneViewport.w != width || phoneViewport.h != height);
        if (bars) {
            // glClear ignores the viewport; scissor keeps the sky out of the side bars.
            GLES30.glClearColor(0,0,0,1);
            GLES30.glClear(buffers);
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST);
            GLES30.glScissor(phoneViewport.x,phoneViewport.y,phoneViewport.w,phoneViewport.h);
        }
        if(environment==0){sky[0]=.49f;sky[1]=.58f;sky[2]=.65f;}
        else VrEnvironments.sky(environment-1,sky);
        GLES30.glClearColor(sky[0],sky[1],sky[2],1f);
        GLES30.glClear(buffers);
        if (bars) GLES30.glDisable(GLES30.GL_SCISSOR_TEST);
        if (mono) {
            drawView(phoneViewport.x,phoneViewport.y,phoneViewport.w,phoneViewport.h,0f,false,true);
        } else {
            int left = width / 2;
            drawView(0,0,left,height,-.5f*ipd,true,true);
            drawView(left,0,width-left,height,.5f*ipd,true,false);
        }
        GLES30.glBindVertexArray(0);
        VrMonoRecorder recorder=sceneRecorder;
        if(recorder!=null)recorder.captureFrame(recordingFrame);
    }

    private void drawRecordingFrame(int w,int h){
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0);
        GLES30.glViewport(0,0,w,h);
        GLES30.glClearColor(sky[0],sky[1],sky[2],1);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT|GLES30.GL_DEPTH_BUFFER_BIT);
        if(!useSpectator||!spectator.isPlaced()){
            drawView(0,0,w,h,0f,false,false);
            return;
        }
        if(!spectator.view(view,relative))return;
        Matrix.perspectiveM(projection,0,SpectatorCamera.FOV_DEGREES,(float)w/h,NEAR,FAR);
        Matrix.multiplyMM(vp,0,projection,0,view,0);
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,vp,0);
        drawAnalogEnvironment();
        if(mode==MODELS)drawErrors();
        avatar.render(relative,avatarSink);
        if(haveHand&&input.source!=VrInput.MARKER)drawSkeleton();
        GLES30.glBindVertexArray(0);
    }

    private void updateOrientation() {
        HeadPose latest = head;
        if (latest == null) return;
        boolean reset = recenterRequested.getAndSet(false);
        if (reset || !referenceSet) {
            Matrix.transposeM(referenceInv, 0, latest.rotation, 0);
            referenceSet = true;
            Arrays.fill(windowPlaced,false);
            panelPose=windowPoses[mode];
            Matrix.setIdentityM(panelPose, 0);
            windowPlaced[mode]=true;
            browserPose.center();windowDrag.reset();windowWasDown=false;errors.release();objectPinch.reset();
            spectator.reset();cameraPlacement=false;
            if(useSpectator)spectator.place(relative);
            haveHand = false;
            if(gesture.isDown())gesture.cancelUntilRelease();
            drawing.end();drawingWithPinch=false;resetAim();
        }
        Matrix.multiplyMM(relative, 0, referenceInv, 0, latest.rotation, 0);

    }
    private void updateHand(long now) {
        if(handResetRequested.getAndSet(false)){
            smoother.reset();filterSample=0;lastObservation=0;
            gesture.cancelUntilRelease();contact.reset();physics.cancelInput();errors.release();objectPinch.reset();
            drawing.end();drawingWithPinch=false;resetAim();
        }
        Hand sample = hand;
        if(sample!=null)lastObservation=sample.at;
        actionHand=sample!=null && now-sample.at<=ACTION_HAND_AGE;
        gestureHand=actionHand?sample:null;
        TrackingTuning cfg = tuning;
        if(sample!=null&&now-sample.at<=MAX_HAND_AGE&&sample.at!=filterSample){
            smoother.update(sample.xyz, sample.at, cfg);
            filterSample=sample.at;
        }
        if(!smoother.sample(smoothedCamera, now, cfg)){
            haveHand=false;actionHand=false;
            if(noHandSince==0)noHandSince=now;
            return;
        }
        VRSpatial.transformJoints(smoothHand, relative, smoothedCamera);
        if(actionHand)VRSpatial.transformJoints(gripLandmarks,relative,gestureHand.xyz);
        haveHand = true;
        noHandSince = 0;
        PinchContact.indexTip(indexWorld,smoothHand);
        PinchContact.midpoint(contactWorld,smoothHand);
        VrSkeleton.fill(handVerts,smoothHand);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,handSolid.vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER,0,VrSkeleton.VERTICES*24,handVerts);
    }

    private float bx() { return 0f; }
    private float by() { return (mode==LAB?.125f:-.008f)*uiScale; }
    private float bw() { return (mode==LAB?.155f:.11f)*uiScale; }
    private float bh() { return (mode==LAB?.052f:.136f)*uiScale; }

    private VrBrowser browser;
    private int browserTexture, libraryTarget, actionTarget, pointed=-1, remembered=-1;
    private long browserRevision;
    private final VrWindowPose browserPose=new VrWindowPose();
    public void setBrowser(VrBrowser browser) { this.browser=browser; }
    private float browserW() { return browserPose.width(uiScale); }
    private float browserH() { return browserPose.height(uiScale); }
    private float browserU(float x) { return browserPose.u(x,uiScale); }
    private float browserV(float y) { return browserPose.v(y,uiScale); }

    private void resetAim() {
        lastAim=0;okSince=0;pressProgress=0f;remembered=-1;stableTarget=-1;stableAt=0;
        aimLocked=false;hover=false;cursorVisible=false;
    }

    private float canvasW(){return .314f*uiScale;}
    private float canvasH(){return .158f*uiScale;}
    private float canvasY(){return -.021f*uiScale;}
    private boolean insideDrawing(float x,float y){return Math.abs(x)<=canvasW()*.5f&&Math.abs(y-canvasY())<=canvasH()*.5f;}

    private int targetAt(float x,float y) {
        float k=uiScale;
        if(mode==LIBRARY)return LibraryLayout.target(x,y,k);
        if(mode==MODELS||mode==ENVIRONMENTS)return SceneMenuLayout.target(mode==MODELS,x/k,y/k);
        if(mode==LAB)return Math.abs(x)<=.092f*k&&Math.abs(y-by())<=.037f*k?0:-1;
        if(mode==CAMERA)return CameraMenu.target(x/k,y/k);
        if(mode==BROWSER){
            float u=browserU(x),v=browserV(y);
            if(u>=0f&&u<=1f&&v>=0f&&v<=1f)return VrBrowser.isClose(u,v)?2:VrBrowser.isDrag(u,v)?WindowGrip.DRAG:0;
            return -1;
        }
        return Math.abs(y-.096f*k)<.025f*k&&Math.abs(x)<.159f*k
            ? (x<-.047f*k?0:x>.047f*k?2:1):-1;
    }

    private void updatePointer(long now) {
        cursorVisible=false;hover=false;pointed=-1;
        // Use unsmoothed finger spacing for press/release without holding back the visual palm.
        gesture.update(gestureHand!=null?gestureHand.xyz:null,input.source==VrInput.HAND,now);
        boolean directHand=input.source==VrInput.HAND&&!input.pad&&!markerStepLast;
        boolean down=selecting(), gripEdge=down&&!windowWasDown;
        windowWasDown=down;
        if(!directHand||!gesture.isDown()) contact.reset();
        if(!selecting()){okLatched=false;aimLocked=false;okSince=0;pressProgress=0;drawingWithPinch=false;}
        float gx=directHand?contactWorld[0]:aimWorldX,gy=directHand?contactWorld[1]:aimWorldY,gz=directHand?contactWorld[2]:aimWorldZ;
        boolean valid=input.source!=VrInput.NONE;
        int source=!valid?WindowDragControl.NONE:directHand?WindowDragControl.HAND:WindowDragControl.PAD;
        if(windowDrag.updateHeld(now,source,valid,down,panelPose,gx,gy,gz,relative[12],relative[13],relative[14])){
            resetAim();drawing.end();return;
        }
        if(!valid || (tableInteractive() && physics.heldIndex()>=0)){
            browserPose.release();drawing.end();errors.release();objectPinch.reset();
            resetAim();return;
        }
        // A held model owns the frame; a ray over a dock or grip cannot consume its input.
        if(mode==MODELS&&errors.heldIndex()>=0){
            updateErrorGrab(directHand);drawing.end();resetAim();return;
        }
        if(mode==MODELS&&directHand&&down&&errors.touchTarget(gx,gy,gz)>=0&&updateErrorGrab(true)){
            resetAim();return;
        }
        float depth=mode==BROWSER?browserPose.z:PANEL_Z;
        // Index tip steers the cursor, with a separate thumb/index midpoint for physical contact.
        boolean hasRay=VRSpatial.projectPointer(pointerRay,panelPose,relative,depth,aimWorldX,aimWorldY,aimWorldZ);
        if(!hasRay){
            if(cameraPlacement&&mode==CAMERA&&gripEdge){placeCamera(gx,gy,gz);return;}
            if(mode==MODELS)updateErrorGrab(directHand);
            if(tableInteractive()&&directHand)contact.update(gesture.isDown(),true,false);
            drawing.end();resetAim();return;
        }
        float x=pointerRay[0],y=pointerRay[1],k=uiScale;
        pointed=mode!=BROWSER&&WindowGrip.hit(mode,x/k,y/k)?WindowGrip.DRAG:targetAt(x,y);
        if(windowDrag.offer(now,source,valid,down,gripEdge,pointed==WindowGrip.DRAG,pointed<0,
                panelPose,gx,gy,gz,mode==BROWSER?browserPose.x:0f,
                mode==BROWSER?browserPose.y:mode==LIBRARY?LibraryLayout.CENTER_Y*uiScale:0f,depth)){
            contact.reset();drawing.end();resetAim();return;
        }
        if(cameraPlacement&&mode==CAMERA&&gripEdge&&pointed<0){placeCamera(gx,gy,gz);return;}
        if(pointed==WindowGrip.DRAG){pointerX=x;pointerY=y;cursorVisible=true;return;}
        if(mode==MODELS && updateErrorGrab(directHand)){pointed=-1;resetAim();return;}
        if(tableInteractive()&&directHand){
            boolean close=physics.handContactTarget(contactWorld[0],contactWorld[1],contactWorld[2])>=0;
            if(contact.update(gesture.isDown(),close,pointed>=0)==PinchContact.OBJECT){
                pointed=-1;resetAim();return;
            }
        }
        pointerX=x;pointerY=y;
        if(mode==LIBRARY){
            cursorVisible=Math.abs(x)<=(LibraryLayout.WIDTH*.5f+.009f)*k&&Math.abs(y-LibraryLayout.CENTER_Y*k)<=(LibraryLayout.HEIGHT*.5f+.024f)*k;
        }else if(tableMode()||mode==MODELS||mode==ENVIRONMENTS||mode==CAMERA){
            cursorVisible=pointed>=0;
        }else if(mode==BROWSER){
            float u=browserU(x),v=browserV(y);
            cursorVisible=u>=-.07f&&u<=1.07f&&v>=-.07f&&v<=1.07f;
        }else{
            cursorVisible=pointed>=0||insideDrawing(x,y);
            if(selecting()&&!okLatched&&!aimLocked&&(insideDrawing(x,y)||drawingWithPinch)){
                drawingWithPinch=true;pointed=-1;
                drawing.stroke(x/(canvasW()*.5f),(y-canvasY())/(canvasH()*.5f),true);
            }else drawing.end();
        }
        hover=pointed>=0;
        if(mode==LIBRARY&&pointed>=0)libraryTarget=pointed;
        if(!selecting()){
            if(pointed!=stableTarget){stableTarget=pointed;stableAt=now;}
            if(pointed>=0){lastAim=now;remembered=pointed;aimX=x;aimY=y;}
            return;
        }
        if(!okLatched&&!aimLocked&&(!input.pad||input.edge)){
            boolean byRecent=directHand&&remembered>=0&&stableTarget==remembered
                &&lastAim-stableAt>=35_000_000L&&now-lastAim<=110_000_000L
                && (pointed<0||pointed==remembered) && (mode!=DRAWING||pointed>=0);
            if((input.pad&&pointed>=0)||byRecent){
                actionTarget=byRecent?remembered:pointed;
                if(mode==LIBRARY)libraryTarget=actionTarget;
                if(!byRecent){aimX=x;aimY=y;}
                aimLocked=true;okSince=now;
            }
        }
        if(aimLocked&&!okLatched){hover=true;cursorVisible=true;pointerX=aimX;pointerY=aimY;}
    }

    private boolean lastErrorHandDown;
    private boolean updateErrorGrab(boolean hand){
        boolean held=errors.heldIndex()>=0;
        if(!held)objectPinch.reset();
        boolean down=hand&&(held?objectPinch.keep(gestureHand.xyz,gesture.isDown(),frameAt):gesture.isDown());
        boolean edge=down&&!lastErrorHandDown;
        lastErrorHandDown=down;
        if(hand)errors.updateTouch(contactWorld[0],contactWorld[1],contactWorld[2],down,edge&&pointed<0,gripLandmarks);
        else errors.updateRay(aimWorldX,aimWorldY,aimWorldZ,relative[12],relative[13],relative[14],
            input.pad,input.edge&&pointed<0);
        return errors.heldIndex()>=0;
    }

    private void pulseClick(long now) {
        if(!selecting()||!aimLocked||input.source==VrInput.NONE||okLatched||tableInteractive()&&physics.heldIndex()>=0)return;
        float hold=Math.max(70_000_000f,Math.min(250_000_000f,tuning.okHoldMs*760_000f));
        pressProgress=Math.min(1f,(now-okSince)/hold);
        if(!input.pad&&pressProgress<1f)return;
        activateTarget();
    }
    private void activateTarget(){
        int previousMode=mode;
        if(mode==LAB) mode=LIBRARY;
        else if(mode==CAMERA){
            if(actionTarget==CameraMenu.BACK){cameraPlacement=false;mode=LIBRARY;}
            else if(actionTarget==CameraMenu.PLACE)cameraPlacement=!cameraPlacement;
            else if(actionTarget==CameraMenu.VIEW){
                cameraPlacement=false;
                useSpectator=!useSpectator;
                if(useSpectator&&!spectator.isPlaced())useSpectator=spectator.place(relative);
            }
        }
        else if(mode==ENVIRONMENTS){
            if(actionTarget==4)mode=LIBRARY;
            else if(actionTarget>=0&&actionTarget<4){
                environment=actionTarget;if(environmentListener!=null)environmentListener.accept(environment);
            }
        }else if(mode==MODELS){
            if(actionTarget==0)mode=LIBRARY;
            else if(actionTarget==1)errors.spawn(relative[12],relative[13],relative[14],-relative[8],-relative[9],-relative[10]);
            else if(actionTarget==2)errors.clear();
        }
        else if(mode==LIBRARY){
            if(actionTarget==LibraryLayout.BROWSER&&browser!=null){
                mode=BROWSER;browser.setLanguage(language());browser.show(true);
            }else if(actionTarget==LibraryLayout.DRAW) mode=DRAWING;
            else if(actionTarget==LibraryLayout.LAB){mode=LAB;physics.reset();}
            else if(actionTarget==LibraryLayout.CAMERA)mode=CAMERA;
            else if(actionTarget==LibraryLayout.ENVIRONMENTS)mode=ENVIRONMENTS;
            else if(actionTarget==LibraryLayout.MODELS)mode=MODELS;
            else if(actionTarget==LibraryLayout.EXIT){Runnable action=exitLibrary;if(action!=null)action.run();}
            else if(actionTarget==LibraryLayout.RECORD){Runnable action=toggleRecording;if(action!=null)action.run();}
        }else if(mode==DRAWING){
            if(actionTarget==0)mode=LIBRARY;
            else if(actionTarget==1)drawing.undo();
            else if(actionTarget==2)drawing.clear();
        }else if(actionTarget==2){
            mode=LIBRARY;browser.show(false);
        }else browser.tap(browserU(aimX),browserV(aimY));
        if(previousMode!=mode){
            selectWindowPose();
            gesture.cancelUntilRelease();contact.reset();input.inhibit();drawing.end();drawingWithPinch=false;
            errors.release();objectPinch.reset();lastErrorHandDown=false;windowDrag.reset();windowWasDown=false;
        }
        okLatched=true;resetAim();
    }

    private void placeCamera(float gx,float gy,float gz){
        float x=gx-relative[12],y=gy-relative[13],z=gz-relative[14];
        float norm=(float)Math.sqrt(x*x+y*y+z*z);
        if(!Float.isFinite(norm)||norm<.03f)return;
        float reach=Math.max(.78f,Math.min(1.6f,norm*2.35f));
        if(spectator.place(relative,relative[12]+x/norm*reach,
            relative[13]+Math.max(-.12f,Math.min(.48f,y/norm*reach))+.13f,relative[14]+z/norm*reach)){
            cameraPlacement=false;useSpectator=true;
            gesture.cancelUntilRelease();input.inhibit();resetAim();
        }
    }

    private void uploadDrawing(){
        paintVertices.clear();
        int end=drawing.count(),begin=Math.max(0,end-4096);
        for(int i=begin;i<end;i++){
            float x0=drawing.x0(i)*canvasW()*.5f,y0=drawing.y0(i)*canvasH()*.5f+canvasY();
            float x1=drawing.x1(i)*canvasW()*.5f,y1=drawing.y1(i)*canvasH()*.5f+canvasY();
            float r=.00175f*uiScale,dx=x1-x0,dy=y1-y0,len=(float)Math.sqrt(dx*dx+dy*dy);
            if(len<.0001f){x0-=r;x1+=r;dy=0f;dx=2f*r;len=dx;}
            float nx=-dy*r/len,ny=dx*r/len,z=PANEL_Z+.002f;
            ink(x0+nx,y0+ny,z);ink(x0-nx,y0-ny,z);ink(x1-nx,y1-ny,z);
            ink(x0+nx,y0+ny,z);ink(x1-nx,y1-ny,z);ink(x1+nx,y1+ny,z);
        }
        paintVertexCount=paintVertices.position()/6;paintVertices.flip();
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,paintVbo);
        if(paintVertexCount>0)GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER,0,paintVertexCount*24,paintVertices);
        lastDrawingCount=end;lastPaintScale=uiScale;
    }
    private void ink(float x,float y,float z){paintVertices.put(x).put(y).put(z).put(0).put(0).put(1);}

    private void drawView(int x,int y,int w,int h,float eye,boolean stereo,boolean updateBrowser) {
        GLES30.glViewport(x,y,w,h);
        Matrix.perspectiveM(projection, 0, fovDegrees, (float) w / h, NEAR, FAR);
        float physical = stereo ? displayWidthMm : 0f;
        if (physical > 0) {
            float targetPx = width * (.5f + eye * 1000f / physical);
            float opticalX = (targetPx - x) * 2f / w - 1f;
            projection[8] = -Math.max(-.55f, Math.min(.55f, opticalX));
        }
        // Invert the camera's rigid transform, then offset each eye along head-local X.
        VRSpatial.eyeView(view,relative,eye);
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0);
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc, 1, false, vp, 0);
        drawAnalogEnvironment();
        if(mode==MODELS)drawErrors();
        if(mode==CAMERA&&spectator.isPlaced())drawCameraModel();
        if(mode==BROWSER) drawBrowser(updateBrowser);
        else if(mode==DRAWING)drawDrawing();
        else if(mode==CAMERA)drawCameraMenu();
        else if(mode==ENVIRONMENTS||mode==MODELS)drawSceneMenu();
        else drawInterface();
        if(mode!=BROWSER)drawWindowGrip();
        if(haveHand&&input.source!=VrInput.MARKER)drawSkeleton();
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        if(cursorVisible)drawCursor();
        else if(tableInteractive()&&input.source==VrInput.MARKER)drawMarkerAim();
        else if(mode==MODELS&&input.source==VrInput.MARKER){
            int i=errors.heldIndex();
            if(i<0)i=errors.rayTarget(aimWorldX,aimWorldY,aimWorldZ,relative[12],relative[13],relative[14]);
            if(i>=0){transform(errors.x(i),errors.y(i)+FloatingErrors.HEIGHT*.67f,errors.z(i),.010f,.010f,.010f);
                draw(sphere,model,1f,1f,1f,1f,false,false);}
        }
        if(input.source==VrInput.HAND&&actionHand&&gesture.isDown())drawPinchContact();
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
    }

    private void drawWindowGrip(){
        float k=uiScale,y=WindowGrip.y(mode)*k,z=PANEL_Z;
        Matrix.multiplyMM(composedV,0,vp,0,panelPose,0);
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,composedV,0);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        boolean active=windowDrag.isHeld()||pointed==WindowGrip.DRAG;
        float half=WindowGrip.halfWidth(mode);
        transform(0,y,z+.004f,half*1.90f*k,WindowGrip.H*.90f*k,1f);
        draw(rounded,model,active?.61f:.22f,active?.42f:.15f,active?.91f:.35f,active?.93f:.80f,false,false);
        for(int i=-1;i<=1;i++){
            transform(i*.011f*k,y,z+.005f,.004f*k,.004f*k,1f);
            draw(rounded,model,.95f,.88f,1f,.95f,false,false);
        }
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);
    }

    private void drawSkeleton() {
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,vp,0);
        GLES30.glUniformMatrix4fv(modelLoc,1,false,identity,0);
        GLES30.glUniform1i(instanceLoc,0);
        GLES30.glUniform1i(litLoc,0);
        GLES30.glUniform4f(tintLoc,1f,1f,1f,1f);
        GLES30.glBindVertexArray(handSolid.vao);
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        GLES30.glLineWidth(2f);
        GLES30.glDrawArrays(GLES30.GL_LINES,0,VrSkeleton.BONES.length);
        GLES30.glDrawArrays(GLES30.GL_POINTS,VrSkeleton.BONES.length,21);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
    }

    private void drawDrawing(){
        float k=uiScale,z=PANEL_Z;
        Matrix.multiplyMM(composedV,0,vp,0,panelPose,0);
        GLES30.glUseProgram(solid);GLES30.glUniformMatrix4fv(vpLoc,1,false,composedV,0);
        transform(0,0,z-.002f,.340f*k,.248f*k,1);
        draw(rounded,model,.02f,.02f,.027f,1,false,false);
        transform(0,canvasY(),z,canvasW(),canvasH(),1);
        draw(rounded,model,.07f,.045f,.13f,1,false,false);
        if(paintVertexCount!=0){
            GLES30.glUniformMatrix4fv(modelLoc,1,false,identity,0);GLES30.glUniform1i(instanceLoc,0);
            GLES30.glUniform1i(litLoc,0);GLES30.glUniform4f(tintLoc,.81f,.64f,1f,1);
            GLES30.glBindVertexArray(paintMesh.vao);GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,paintVertexCount);
        }
        for(int i=0;i<3;i++){
            transform((i-1)*.105f*k,.096f*k,z,.095f*k,.037f*k,1);
            draw(rounded,model,pointed==i?.54f:.27f,pointed==i?.34f:.18f,pointed==i?.85f:.46f,1,false,false);
        }
        GLES30.glUseProgram(text);GLES30.glUniformMatrix4fv(textVpLoc,1,false,composedV,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);
        GLES30.glEnable(GLES30.GL_BLEND);GLES30.glBlendFunc(GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        label(2,-.105f*k,.096f*k,z+.002f,.088f*k,.026f*k);
        label(4,0,.096f*k,z+.002f,.089f*k,.026f*k);
        label(5,.105f*k,.096f*k,z+.002f,.089f*k,.026f*k);
        label(6,0,-.113f*k,z+.002f,.244f*k,.021f*k);
        GLES30.glDepthMask(true);GLES30.glDisable(GLES30.GL_BLEND);
    }

    private void drawInterface() {
        float k=uiScale,z=PANEL_Z;
        Matrix.multiplyMM(composedV,0,vp,0,panelPose,0);
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,composedV,0);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glDepthMask(false);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        if(mode==LIBRARY){
            transform(0,LibraryLayout.CENTER_Y*k,z-.004f,LibraryLayout.WIDTH*k,LibraryLayout.HEIGHT*k,1);
            draw(rounded,model,.076f,.068f,.093f,.94f,false,false);
            transform(0,-.092f*k,z-.003f,.339f*k,.0012f*k,1);
            draw(plane,model,1f,1f,1f,.14f,false,false);
            for(int i=0;i<LibraryLayout.COUNT;i++){
                boolean hot=hover&&libraryTarget==i;
                boolean rec=i==LibraryLayout.RECORD&&recording;
                float zoom=hot&&LibraryLayout.isTile(i)?1.11f:1f;
                transform(LibraryLayout.x(i)*k,LibraryLayout.y(i)*k,z-.002f,
                    LibraryLayout.width(i)*k*zoom,LibraryLayout.height(i)*k*zoom,1);
                draw(rounded,model,rec?.72f:hot?.56f:.42f,rec?.19f:hot?.39f:.34f,
                    rec?.30f:hot?.82f:.53f,rec?.69f:hot?.76f:LibraryLayout.isTile(i)?.48f:.19f,false,false);
            }
        }else if(mode==LAB){
            transform(bx(),by(),z,bw(),bh(),1);
            draw(rounded,model,.022f,.020f,.029f,hover?.95f:.9f,false,false);
        }
        if(hover&&pressProgress>0f){
            float cx=mode==LIBRARY?LibraryLayout.x(libraryTarget)*k:bx();
            float cy=mode==LIBRARY?LibraryLayout.y(libraryTarget)*k:by();
            float span=mode==LIBRARY?LibraryLayout.width(libraryTarget)*k:bw(),w=span*.85f*pressProgress;
            float height=mode==LIBRARY?LibraryLayout.height(libraryTarget)*k:bh();
            transform(cx-span*.425f+w*.5f,cy-height*.45f,z+.004f,w,.002f*k,1);
            draw(plane,model,1f,1f,1f,.82f,false,false);
        }

        GLES30.glUseProgram(text);
        GLES30.glUniformMatrix4fv(textVpLoc,1,false,composedV,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);
        GLES30.glBlendFunc(GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        if(mode==LIBRARY){
            boolean showName=hover&&LibraryLayout.isTile(libraryTarget);
            label(showName?LibraryLayout.label(libraryTarget):0,0,-.008f*k,z+.003f,.142f*k,.024f*k);
            for(int i=0;i<LibraryLayout.COUNT;i++)if(LibraryLayout.isTile(i)){
                float sz=(hover&&libraryTarget==i?.038f:.031f)*k;
                symbol(LibraryLayout.icon(i),LibraryLayout.x(i)*k,LibraryLayout.y(i)*k,z+.003f,sz);
            }
            symbol(recording?13:12,-.109f*k,LibraryLayout.y(LibraryLayout.RECORD)*k,z+.003f,.020f*k);
            label(recording?16:15,-.054f*k,LibraryLayout.y(LibraryLayout.RECORD)*k,z+.003f,.084f*k,.018f*k);
            symbol(11,.020f*k,LibraryLayout.y(LibraryLayout.EXIT)*k,z+.003f,.020f*k);
            label(14,.078f*k,LibraryLayout.y(LibraryLayout.EXIT)*k,z+.003f,.084f*k,.018f*k);
        }else label(2,bx(),by(),z+.003f,bw()*.90f,bh()*.74f);
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);
    }

    private void drawErrors(){
        for(int i=0;i<FloatingErrors.COUNT;i++)if(errors.active(i)){
            System.arraycopy(errors.rotation(i),0,model,0,16);
            model[12]=errors.x(i);model[13]=errors.y(i);model[14]=errors.z(i);
            Matrix.scaleM(model,0,FloatingErrors.WIDTH,FloatingErrors.HEIGHT/.30f,FloatingErrors.DEPTH/.13f);
            draw(errorMesh,model,.98f,.035f,.075f,1f,true,false);
        }
    }
    private void drawSceneMenu(){
        final boolean models=mode==MODELS;
        float k=uiScale,z=PANEL_Z;
        Matrix.multiplyMM(composedV,0,vp,0,panelPose,0);
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,composedV,0);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        transform(0,models?.091f*k:.015f*k,z-.004f,.325f*k,models?.151f*k:.221f*k,1);
        draw(rounded,model,.015f,.015f,.019f,.96f,false,false);
        for(int i=0;i<SceneMenuLayout.count(models);i++){
            boolean hot=pointed==i||(aimLocked&&actionTarget==i);
            boolean selected=!models&&i==environment;
            transform(SceneMenuLayout.x(models,i)*k,SceneMenuLayout.y(models,i)*k,z-.002f,
                SceneMenuLayout.w(models,i)*k,SceneMenuLayout.H*k,1);
            draw(rounded,model,selected?.70f:1f,selected?.48f:1f,selected?.99f:1f,hot?.35f:selected?.23f:.09f,false,false);
            if(hot&&aimLocked&&pressProgress>0f){
                float ww=SceneMenuLayout.w(models,i)*.86f*k;
                transform(SceneMenuLayout.x(models,i)*k-ww*(1f-pressProgress)*.5f,
                    (SceneMenuLayout.y(models,i)-.017f)*k,z+.004f,ww*pressProgress,.002f*k,1);
                draw(plane,model,.78f,.55f,1f,1f,false,false);
            }
        }
        GLES30.glUseProgram(text);
        GLES30.glUniformMatrix4fv(textVpLoc,1,false,composedV,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);
        GLES30.glBlendFunc(GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        label(models?28:27,0,(models?.143f:.109f)*k,z+.003f,.184f*k,.022f*k);
        for(int i=0;i<SceneMenuLayout.count(models);i++){
            int row=models?(i==0?2:i==1?33:34):i<4?29+i:2;
            if(models&&i==1){
                atlas(row,-.048f*k,SceneMenuLayout.y(true,i)*k,z+.003f,.135f*k,.027f*k,110f/TEX_W,402f/TEX_W);
                symbol(36,.080f*k,SceneMenuLayout.y(true,i)*k,z+.003f,.024f*k);
            }else label(row,SceneMenuLayout.x(models,i)*k,SceneMenuLayout.y(models,i)*k,z+.003f,
                SceneMenuLayout.w(models,i)*.93f*k,.026f*k);
        }
        if(models){
            int count=0;
            for(int i=0;i<FloatingErrors.COUNT;i++)if(errors.active(i))count++;
            drawNumber(count,.125f*k,.143f*k,z+.004f,k);
        }
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);
    }

    private void drawCameraModel(){
        transform(spectator.x(),spectator.y(),spectator.z(),.072f,.051f,.042f);
        draw(cube,model,.47f,.34f,.78f,1f,true,false);
        transform(spectator.x(),spectator.y()+.032f,spectator.z(),.014f,.014f,.014f);
        draw(sphere,model,1f,.88f,.95f,1f,false,false);
    }

    private void drawCameraMenu(){
        float k=uiScale,z=PANEL_Z;
        Matrix.multiplyMM(composedV,0,vp,0,panelPose,0);
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,composedV,0);
        GLES30.glEnable(GLES30.GL_BLEND);GLES30.glDepthMask(false);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        transform(0,0,z-.004f,.35f*k,.147f*k,1f);
        draw(rounded,model,.016f,.013f,.024f,.94f,false,false);
        for(int i=0;i<CameraMenu.COUNT;i++){
            boolean hot=pointed==i||aimLocked&&actionTarget==i;
            transform(CameraMenu.x(i)*k,CameraMenu.y(i)*k,z,.101f*k,.040f*k,1f);
            draw(rounded,model,.63f,.50f,.90f,hot?.52f:.22f,false,false);
        }
        GLES30.glUseProgram(text);
        GLES30.glUniformMatrix4fv(textVpLoc,1,false,composedV,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);
        GLES30.glBlendFunc(GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        label(17,0,.048f*k,z+.003f,.187f*k,.031f*k);
        label(2,CameraMenu.x(0)*k,.004f*k,z+.003f,.098f*k,.026f*k);
        label(cameraPlacement?24:18,0,.004f*k,z+.003f,.097f*k,.026f*k);
        label(useSpectator?20:19,CameraMenu.x(2)*k,.004f*k,z+.003f,.097f*k,.026f*k);
        label(cameraPlacement?21:spectator.isPlaced()?22:23,0,-.045f*k,z+.003f,.280f*k,.022f*k);
        GLES30.glDepthMask(true);GLES30.glDisable(GLES30.GL_BLEND);
    }

    private void drawNumber(int value,float x,float y,float z,float k){
        float digitW=.0135f*k;
        if(value>=10){
            drawDigit(value/10,x-digitW*.44f,y,z,digitW,.020f*k);
            x+=digitW*.44f;
        }
        drawDigit(value%10,x,y,z,digitW,.020f*k);
    }
    private void drawDigit(int digit,float x,float y,float z,float w,float h){
        float l=16f+48f*digit;
        atlas(26,x,y,z,w,h,(l+.5f)/TEX_W,(l+47.5f)/TEX_W);
    }

    private void drawBrowser(boolean update) {
        Matrix.multiplyMM(composedV,0,vp,0,panelPose,0);
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,composedV,0);
        transform(browserPose.x,browserPose.y,browserPose.z-.010f,browserW(),browserH(),.014f);
        draw(cube,model,.22f,.14f,.39f,1f,true,false);
        transform(browserPose.x,browserPose.y,browserPose.z-.001f,browserW()+.005f*uiScale,browserH()+.005f*uiScale,1);
        draw(rounded,model,windowDrag.isHeld()?.63f:.34f,windowDrag.isHeld()?.44f:.22f,windowDrag.isHeld()?.92f:.53f,1f,false,false);
        GLES30.glUseProgram(text);
        GLES30.glUniformMatrix4fv(textVpLoc,1,false,composedV,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,browserTexture);
        if(update) browserRevision=browser.upload(browserRevision);
        if(browserRevision>0){
            transform(browserPose.x,browserPose.y,browserPose.z,browserW(),browserH(),1);
            GLES30.glUniformMatrix4fv(textModelLoc,1,false,model,0);
            GLES30.glUniform2f(bandLoc,0f,1f);
            GLES30.glUniform2f(cropLoc,0f,1f);
            GLES30.glBindVertexArray(plane.vao);
            GLES30.glDrawArrays(plane.primitive,0,plane.vertices);
        }
    }

    private void drawPinchContact(){
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,vp,0);
        transform(contactWorld[0],contactWorld[1],contactWorld[2],.016f,.016f,.016f);
        draw(sphere,model,.25f,.14f,.43f,1f,false,false);
        transform(contactWorld[0],contactWorld[1],contactWorld[2],.012f,.012f,.012f);
        draw(sphere,model,1f,1f,1f,1f,false,false);
    }

    private void drawMarkerAim(){
        GLES30.glUseProgram(solid);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,vp,0);
        int target=physics.markerTarget(aimWorldX,aimWorldY,aimWorldZ,relative[12],relative[13],relative[14]);
        float x=aimWorldX,y=aimWorldY,z=aimWorldZ;
        if(target>=0){
            SimplePhysicsEngine.Cube object=physics.cubes[target];
            x=object.x;y=object.y+object.size*.65f;z=object.z;
        }
        transform(x,y,z,.010f,.010f,.010f);
        draw(sphere,model,1f,1f,1f,1f,false,false);
    }
    private void drawCursor() {
        GLES30.glUseProgram(solid);
        Matrix.multiplyMM(composedV,0,vp,0,panelPose,0);
        GLES30.glUniformMatrix4fv(vpLoc,1,false,composedV,0);
        boolean pressing=gesture.feedback(actionHand,aimLocked,okLatched);
        float k=uiScale,s=.0062f,z=(mode==BROWSER?browserPose.z:PANEL_Z)+.002f;
        GLES30.glDepthMask(false);
        transform(pointerX,pointerY,z,1.6f*s*k,1.6f*s*k,1f);
        Matrix.rotateM(model,0,45f,0f,0f,1f);
        draw(plane,model,pressing?.63f:.13f,pressing?.39f:.08f,pressing?.94f:.23f,1,false,false);
        transform(pointerX,pointerY,z+.0005f,s*k,s*k,1f);
        Matrix.rotateM(model,0,45f,0f,0f,1f);
        draw(plane,model,1f,1f,1f,1f,false,false);
        GLES30.glDepthMask(true);
    }
    private void symbol(int row,float x,float y,float z,float size) {
        atlas(row,x,y,z,size,size,.5f-(ROW*.5f)/TEX_W,.5f+(ROW*.5f)/TEX_W);
    }

    private void label(int row, float x, float y, float z, float w, float h) {
        atlas(row,x,y,z,w,h,0f,1f);
    }

    private void atlas(int row,float x,float y,float z,float w,float h,float l,float r) {
        transform(x, y, z, w, h, 1f);
        GLES30.glUniformMatrix4fv(textModelLoc, 1, false, model, 0);
        GLES30.glUniform2f(cropLoc,l,r);
        GLES30.glUniform2f(bandLoc, (row * ROW + .5f) / TEX_H, ((row+1) * ROW - .5f) / TEX_H);
        GLES30.glBindVertexArray(plane.vao);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, plane.vertices);
    }

    private void transform(float x, float y, float z, float sx, float sy, float sz) {
        Matrix.setIdentityM(model, 0);
        model[0] = sx; model[5] = sy; model[10] = sz;
        model[12] = x; model[13] = y; model[14] = z;
    }
    private void draw(Mesh m, float[] transform, float r, float g, float b, float a, boolean lit, boolean instanced) {
        GLES30.glUniformMatrix4fv(modelLoc, 1, false, transform, 0);
        GLES30.glUniform4f(tintLoc, r, g, b, a);
        GLES30.glUniform1i(instanceLoc, instanced ? 1 : 0);
        GLES30.glUniform1i(litLoc, lit ? 1 : 0);
        GLES30.glBindVertexArray(m.vao);
        if (instanced) GLES30.glDrawArraysInstanced(m.primitive, 0, m.vertices, 21);
        else GLES30.glDrawArrays(m.primitive, 0, m.vertices);
    }

    private static Mesh mesh(float[] data, int primitive, int usage) {
        int[] v = new int[1];
        GLES30.glGenVertexArrays(1, v, 0);
        int vao = v[0], vbo = bufferId();
        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        FloatBuffer f = floats(data.length);
        f.put(data).flip();
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.length * 4, f, usage);
        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12);
        GLES30.glBindVertexArray(0);
        return new Mesh(vao, vbo, data.length/6, primitive);
    }
    private static FloatBuffer floats(int n) {
        return ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
    private static int bufferId() {
        int[] b = new int[1];
        GLES30.glGenBuffers(1, b, 0);
        return b[0];
    }
    private static int shader(int kind, String source) {
        int id = GLES30.glCreateShader(kind);
        GLES30.glShaderSource(id, source);
        GLES30.glCompileShader(id);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(id, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES30.glGetShaderInfoLog(id);
            GLES30.glDeleteShader(id);
            throw new IllegalStateException("GLES shader: " + log);
        }
        return id;
    }
    private static int program(String vert, String frag) {
        int vs = shader(GLES30.GL_VERTEX_SHADER, vert), fs = shader(GLES30.GL_FRAGMENT_SHADER, frag);
        int p = GLES30.glCreateProgram();
        GLES30.glAttachShader(p, vs); GLES30.glAttachShader(p, fs);
        GLES30.glLinkProgram(p);
        GLES30.glDeleteShader(vs); GLES30.glDeleteShader(fs);
        int[] ok = new int[1];
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES30.glGetProgramInfoLog(p);
            GLES30.glDeleteProgram(p);
            throw new IllegalStateException("GLES program: " + log);
        }
        return p;
    }
    private static int buildAtlas(int locale) {
        Bitmap bitmap = Bitmap.createBitmap(TEX_W, TEX_H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setColor(Color.WHITE);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < LABELS[locale].length; i++) {
            p.setTextSize(38);
            float width = p.measureText(LABELS[locale][i]);
            if (width > TEX_W-22) p.setTextSize(38 * (TEX_W-22)/width);
            c.drawText(LABELS[locale][i], TEX_W*.5f, i*ROW+ROW*.5f - (p.ascent()+p.descent())*.5f, p);
        }
        for(int i=0;i<EXTRA_LABELS[locale].length;i++)
            c.drawText(EXTRA_LABELS[locale][i],TEX_W*.5f,(14+i)*ROW+ROW*.5f-(p.ascent()+p.descent())*.5f,p);
        p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.3f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        c.save();c.translate(TEX_W*.5f,ROW*8.5f);
        Path box=new Path();
        box.moveTo(0,-25);box.lineTo(22,-13);box.lineTo(22,13);box.lineTo(0,25);
        box.lineTo(-22,13);box.lineTo(-22,-13);box.close();
        c.drawPath(box,p);c.drawLine(0,0,0,25,p);c.drawLine(-22,-13,0,0,p);c.drawLine(22,-13,0,0,p);
        c.restore();
        c.save();c.translate(TEX_W*.5f,ROW*9.5f);
        c.drawCircle(0,0,23,p);c.drawOval(-11,-23,11,23,p);
        c.drawLine(-22,0,22,0,p);c.drawLine(-19,-11,19,-11,p);c.drawLine(-19,11,19,11,p);
        c.restore();
        c.save();c.translate(TEX_W*.5f,ROW*10.5f);
        Path pencil=new Path();pencil.moveTo(-22,21);pencil.lineTo(-17,5);pencil.lineTo(13,-25);
        pencil.lineTo(25,-13);pencil.lineTo(-5,17);pencil.close();
        c.drawPath(pencil,p);c.drawLine(6,-18,18,-6,p);c.drawLine(-17,5,-5,17,p);
        c.restore();
        c.save();c.translate(TEX_W*.5f,ROW*11.5f);
        c.drawRect(-3,-23,23,23,p);c.drawLine(-23,0,13,0,p);
        c.drawLine(-23,0,-13,-10,p);c.drawLine(-23,0,-13,10,p);
        c.restore();
        c.save();c.translate(TEX_W*.5f,ROW*12.5f);
        c.drawCircle(0,0,22,p);p.setStyle(Paint.Style.FILL);c.drawCircle(0,0,13,p);c.restore();
        c.save();c.translate(TEX_W*.5f,ROW*13.5f);
        c.drawRoundRect(-16,-16,16,16,3,3,p);c.restore();
        p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);
        for(int i=0;i<CAMERA_LABELS[locale].length;i++){
            float size=i==0?45f:37f;
            p.setTextSize(size);
            String label=CAMERA_LABELS[locale][i];
            float width=p.measureText(label),max=i==0?315f:TEX_W-22f;
            if(width>max)p.setTextSize(size*max/width);
            c.drawText(label,TEX_W*.5f,(17+i+.5f)*ROW-(p.ascent()+p.descent())*.5f,p);
        }
        p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);
        c.save();c.translate(TEX_W*.5f,25.5f*ROW);
        c.drawRoundRect(-23,-16,11,16,5,5,p);
        c.drawLine(11,-8,24,-15,p);c.drawLine(24,-15,24,15,p);c.drawLine(24,15,11,8,p);
        c.restore();
        p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);p.setTextSize(47);
        for(int i=0;i<10;i++)
            c.drawText(Integer.toString(i),40+48*i,26.5f*ROW-(p.ascent()+p.descent())*.5f,p);
        p.setTextSize(34);
        for(int i=0;i<8;i++){
            String title=i==6?"ERROR":SCENE_LABELS[locale][i];
            float measure=p.measureText(title);
            p.setTextSize(measure>TEX_W-20?34*(TEX_W-20)/measure:34);
            c.drawText(title,TEX_W*.5f,(27.5f+i)*ROW-(p.ascent()+p.descent())*.5f,p);
            p.setTextSize(34);
        }
        p.setStyle(Paint.Style.STROKE);
        c.save();c.translate(TEX_W*.5f,35.5f*ROW);
        c.drawOval(-24,-10,24,10,p);c.rotate(-27);c.drawOval(-24,-10,24,10,p);
        c.drawCircle(0,0,13,p);c.restore();
        c.save();c.translate(TEX_W*.5f,36.5f*ROW);
        c.drawRoundRect(-23,-18,23,18,5,5,p);
        c.drawLine(0,-10,0,10,p);c.drawLine(-10,0,10,0,p);c.restore();
        int[] id = new int[1];
        GLES30.glGenTextures(1, id, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0);
        bitmap.recycle();
        return id[0];
    }
    private static float[] sphereData() {
        final int rings=10, sides=18;
        float[] vertices=new float[rings*sides*36];
        int offset=0;
        final int[] di={0,1,0,0,1,1}, dj={0,0,1,1,0,1};
        for(int i=0;i<rings;i++) for(int j=0;j<sides;j++) for(int v=0;v<6;v++){
            double phi=Math.PI*(i+di[v])/rings, theta=2*Math.PI*(j+dj[v])/sides;
            float x=(float)(Math.sin(phi)*Math.cos(theta)), y=(float)Math.cos(phi), z=(float)(Math.sin(phi)*Math.sin(theta));
            vertices[offset++]=.5f*x; vertices[offset++]=.5f*y; vertices[offset++]=.5f*z;
            vertices[offset++]=x; vertices[offset++]=y; vertices[offset++]=z;
        }
        return vertices;
    }

    private static float[] cubeData() {
        float[][] corners = {
            {-.5f,-.5f,-.5f}, {.5f,-.5f,-.5f}, {-.5f,.5f,-.5f}, {.5f,.5f,-.5f},
            {-.5f,-.5f,.5f}, {.5f,-.5f,.5f}, {-.5f,.5f,.5f}, {.5f,.5f,.5f}
        };
        int[][] faces = {{0,2,1,3},{4,5,6,7},{0,4,2,6},{1,3,5,7},{0,1,4,5},{2,6,3,7}};
        float[][] normals = {{0,0,-1},{0,0,1},{-1,0,0},{1,0,0},{0,-1,0},{0,1,0}};
        int[] tri = {0,1,2,2,1,3};
        float[] out = new float[36*6];
        int i = 0;
        for (int f = 0; f < 6; f++) for (int j : tri) {
            System.arraycopy(corners[faces[f][j]],0,out,i,3);
            System.arraycopy(normals[f],0,out,i+3,3);
            i += 6;
        }
        return out;
    }
    private static void vertex(FloatBuffer buffer,float x,float y,float z) {
        buffer.put(x).put(y).put(z).put(0).put(0).put(1);
    }
    private static float[] jointData() {
        float[][] shape={{1,0,0},{0,1,0},{-1,0,0},{0,-1,0},{0,0,1},{0,0,-1}};
        float[] out=new float[24*6]; int n=0;
        for(int tip=4;tip<6;tip++)for(int edge=0;edge<4;edge++) {
            for(int j:new int[]{tip,edge,(edge+1)%4}) {
                System.arraycopy(shape[j],0,out,n,3);
                System.arraycopy(shape[j],0,out,n+3,3); n+=6;
            }
        }
        return out;
    }
    private static float[] roundedData() {
        final int perCorner=4,count=perCorner*4;
        float[] data=new float[count*18],xs=new float[count],ys=new float[count];int n=0;
        final float radius=.048f, offset=.5f-radius;
        for(int i=0;i<count;i++){
            int quadrant=i/perCorner;
            float theta=(float)((quadrant+(i%perCorner)/(float)(perCorner-1))*Math.PI*.5);
            float cx=(quadrant==0||quadrant==3)?offset:-offset;
            float cy=quadrant<2?offset:-offset;
            xs[i]=cx+radius*(float)Math.cos(theta);
            ys[i]=cy+radius*(float)Math.sin(theta);
        }
        for(int i=0;i<count;i++){
            data[n+5]=1f;n+=6;
            data[n]=xs[i];data[n+1]=ys[i];data[n+5]=1f;n+=6;
            int j=(i+1)%count;
            data[n]=xs[j];data[n+1]=ys[j];data[n+5]=1f;n+=6;
        }
        return data;
    }
    /** The same room is drawn behind all four app modes. */
    private void drawAnalogEnvironment() {
        float floor=SimplePhysicsEngine.FLOOR_Y, y=SimplePhysicsEngine.TABLE_Y;
        float tx=SimplePhysicsEngine.TABLE_X,tz=SimplePhysicsEngine.TABLE_Z;
        float tw=SimplePhysicsEngine.TABLE_WIDTH,td=SimplePhysicsEngine.TABLE_DEPTH;
        if(environment==0){
            worldBox(0,floor-.014f,0,6.65f,.028f,6.65f,.41f,.45f,.47f);
            draw(grid,identity,.65f,.67f,.67f,1f,false,false);
        }else VrEnvironments.render(environment-1,world);
        // Keep the common sky and grid, but furniture and objects belong only to HandLab.
        if(!tableMode())return;
        final float slab=.033f;
        worldBox(tx,y-slab*.5f,tz,tw,slab,td,.58f,.61f,.62f);
        float leg=y-slab-floor;
        for(int side=-1;side<=1;side+=2)for(int end=-1;end<=1;end+=2)
            worldBox(tx+side*(tw*.5f-.035f),y-slab-leg*.5f,tz+end*(td*.5f-.027f),.042f,leg,.042f,.32f,.35f,.37f);

        // Uncluttered, static storage props sit outside the usable physics tabletop.
        worldBox(-.46f,floor+.067f,-.87f,.26f,.134f,.23f,.47f,.51f,.52f);
        worldBox(-.49f,floor+.18f,-.89f,.18f,.092f,.17f,.54f,.57f,.58f);
        worldBox(-.52f,floor+.257f,-.88f,.104f,.062f,.12f,.64f,.61f,.50f);
        worldBox(-.32f,floor+.057f,-1.11f,.18f,.114f,.16f,.45f,.49f,.51f);
        float cx=.45f, cz=-.75f, cw=.235f, cy=floor+cw*.5f;
        worldBox(cx,cy,cz,cw,cw,cw,.19f,.24f,.26f);
        for(int i=-1;i<=1;i+=2){
            worldBox(cx+i*.103f,cy,cz+.119f,.027f,.23f,.014f,.33f,.39f,.41f);
            worldBox(cx,cy+i*.10f,cz+.119f,.23f,.027f,.014f,.33f,.39f,.41f);
        }
        transform(cx,cy,cz+.130f,1f,1f,1f);
        Matrix.rotateM(model,0,42f,0f,0f,1f);
        Matrix.scaleM(model,0,.253f,.026f,.017f);
        draw(cube,model,.37f,.43f,.45f,1f,true,false);
        transform(cx,cy,cz+.132f,1f,1f,1f);
        Matrix.rotateM(model,0,-42f,0f,0f,1f);
        Matrix.scaleM(model,0,.253f,.026f,.017f);
        draw(cube,model,.34f,.40f,.42f,1f,true,false);
        for(int i=0;i<physics.cubes.length;i++){
            SimplePhysicsEngine.Cube item=physics.cubes[i];
            System.arraycopy(item.rotation,0,model,0,16);
            model[12]=item.x;model[13]=item.y;model[14]=item.z;
            Matrix.scaleM(model,0,item.size,item.size,item.size);
            if(item.sphere){
                if(i==8)draw(sphere,model,1f,.45f,.13f,1f,true,false);
                else draw(sphere,model,.51f,.65f,.70f,1f,true,false);
            } else if(i==2){
                draw(cube,model,.91f,.68f,.25f,1f,true,false);
            } else if(i==0){
                draw(cube,model,.66f,.42f,.24f,1f,true,false);
                for(int stripe=-1;stripe<=1;stripe++){
                    System.arraycopy(item.rotation,0,model,0,16);
                    model[12]=item.x;model[13]=item.y;model[14]=item.z;
                    Matrix.translateM(model,0,0,item.size*.501f,stripe*item.size*.22f);
                    Matrix.scaleM(model,0,item.size*.88f,.0004f,item.size*.035f);
                    draw(cube,model,.42f,.25f,.14f,1f,false,false);
                }
            } else {
                draw(cube,model,.65f,.70f,.71f,1f,true,false);
            }
        }
    }

    private void worldBox(float x,float y,float z,float w,float h,float d,float r,float g,float b){
        transform(x,y,z,w,h,d);
        draw(cube,model,r,g,b,1f,true,false);
    }

    private static float[] gridData() {
        float[] data = new float[41*4*6];
        int n = 0;
        float y = SimplePhysicsEngine.FLOOR_Y + .0015f;
        for (int i = -20; i <= 20; i++) {
            float p = i*.16f;
            n = linePoint(data,n,-3.2f,y,p);
            n = linePoint(data,n,3.2f,y,p);
            n = linePoint(data,n,p,y,-3.2f);
            n = linePoint(data,n,p,y,3.2f);
        }
        return data;
    }
    private static int linePoint(float[] a, int n, float x, float y, float z) {
        a[n++] = x; a[n++] = y; a[n++] = z; a[n++] = 0; a[n++] = 1; a[n++] = 0;
        return n;
    }
}
