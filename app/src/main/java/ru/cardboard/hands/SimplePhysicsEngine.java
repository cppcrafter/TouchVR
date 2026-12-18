package ru.cardboard.hands;

/**
 * Small fixed-step simulation in metres, +Y up, -Z in front.
 * All methods and readable cube transforms belong to one thread (the GL renderer).
 * Rotation is real; collision uses the conservative world AABB of each oriented cube.
 */
public final class SimplePhysicsEngine {
    public static final float TABLE_X=0f, TABLE_Y=-.165f, TABLE_Z=-.350f;
    public static final float TABLE_WIDTH=.58f, TABLE_DEPTH=.30f, FLOOR_Y=-.51f;
    private static final float HZ=180f, H=1f/HZ, MAX_FRAME=.05f;
    private static final float E=.00001f, MAX_LINEAR=4f, MAX_ANGULAR=19f;
    private static final float[] SIZES={.050f,.061f,.069f,.046f,.054f,.064f,.049f,.043f,.059f,.049f,.055f,.046f};
    private static final float[] START_X={-.175f,0f,.175f,-.175f,0f,.175f,-.246f,.242f,0f,.135f,-.09f,.09f};
    private static final float[] START_Z={-.298f,-.385f,-.298f,-.432f,-.462f,-.435f,-.375f,-.376f,-.298f,-.377f,-.476f,-.476f};

    public static final class Cube {
        public float x,y,z;
        public final float size;
        public final boolean sphere;
        /** Column-major matrix; multiply by local scale after rotation. */
        public final float[] rotation=new float[16];
        private final float invMass;
        private float vx,vy,vz, wx,wy,wz, hx,hy,hz;
        private Cube(float size, boolean sphere) {
            this.sphere=sphere;
            this.size=size;
            invMass=.001f/(size*size*size*(sphere?.524f:1f));
        }
    }

    public final Cube[] cubes=new Cube[SIZES.length];
    private final float[] palm=new float[16], localRotation=new float[16];
    private final float[] oldRotation=new float[16], increment=new float[16], rotated=new float[16];
    private static final int RANGE_BALL=8;
    private int rangeTargetCount;
    private float rangeBallSleep;
    private boolean rangeBallThrown;
    private final float[] rangeX=new float[8],rangeY=new float[8],rangeZ=new float[8],rangeImpact=new float[8];
    private final boolean[] rangeDown=new boolean[8];

    private float accumulator, anchorX,anchorY,anchorZ, offsetX,offsetY,offsetZ;
    private int held=-1, activeFinger=0;
    private boolean pinching, markerHeld, handContactArmed=true, gravity = true;
    public static final float HAND_CONTACT_TOLERANCE=.026f;
    public boolean gravityEnabled(){return gravity;}
    public void toggleGravity(){gravity=!gravity;}

    public SimplePhysicsEngine() {
        for(int i=0;i<cubes.length;i++) cubes[i]=new Cube(SIZES[i], i>=8);
        reset();
    }

    public int heldIndex(){return held;}

    /** Restores the lab, including gesture state; no allocation. */
    public void reset() {
        rangeTargetCount=0;
        accumulator=0;
        held=-1;
        activeFinger=0;
        pinching=false;markerHeld=false;handContactArmed=true;
        for(int i=0;i<cubes.length;i++){
            Cube c=cubes[i];
            c.x=START_X[i]; c.y=TABLE_Y+c.size*.5f; c.z=START_Z[i];
            c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0;
            identity(c.rotation); extents(c);
        }
    }

    /** Sets up a separate minigame without changing the table or sandbox defaults. */
    public void resetRange(int round){
        reset();
        rangeTargetCount=round<=1?4:round==2?6:8;
        gravity=true;
        float[] xs=round<=1?new float[]{-.112f,.112f}:round==2?new float[]{-.145f,0f,.145f}:new float[]{-.203f,-.069f,.069f,.203f};
        for(int i=0;i<rangeTargetCount;i+=2){
            int tower=i/2;
            float x=xs[tower],z=round>=3&&tower%2==1?-.401f:-.454f;
            float base=TABLE_Y;
            for(int j=i;j<i+2;j++){
                Cube c=cubes[j];
                c.x=rangeX[j]=x;c.y=rangeY[j]=base+c.size*.5f;c.z=rangeZ[j]=z;
                rangeDown[j]=false;rangeImpact[j]=0f;
                base+=c.size;
            }
        }
        respawnRangeBall();
    }

    public boolean isBodyActive(int index){
        return index>=0&&index<cubes.length&&(rangeTargetCount==0||isRangeBall(index)||isRangeTarget(index));
    }
    public boolean isRangeBall(int index){return rangeTargetCount>0&&index==RANGE_BALL;}
    public boolean isRangeTarget(int index){return index>=0&&index<rangeTargetCount;}
    public boolean isRangeTargetDown(int index){return isRangeTarget(index)&&rangeDown[index];}

    public void respawnRangeBall(){
        if(rangeTargetCount==0)return;
        if(held==RANGE_BALL)cancelInput();
        Cube c=cubes[RANGE_BALL];
        rangeBallSleep=0f;rangeBallThrown=false;
        c.x=0f;c.y=TABLE_Y+c.size*.5f;c.z=-.244f;
        c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0f;
        identity(c.rotation);extents(c);
    }

    public boolean shouldRespawnRangeBall(){
        if(rangeTargetCount==0||held==RANGE_BALL||!rangeBallThrown)return false;
        Cube c=cubes[RANGE_BALL];
        return rangeBallSleep>=.80f||Math.abs(c.x)>.88f||c.z< -1.32f||c.z>.18f
            ||c.y<TABLE_Y-.19f;
    }

    private boolean grabbable(int i){return rangeTargetCount==0||i==RANGE_BALL;}

    /**
     * Applies current world-space landmarks (21 packed XYZ triples), then runs at most
     * nine fixed physics steps. null means tracking lost; that drops instead of throwing.
     */
    public void step(float seconds,float[] hand) {
        float dt=Float.isFinite(seconds)?clamp(seconds,0,MAX_FRAME):0;
        if(markerHeld) dropMarker();
        track(hand,dt);
        advance(dt);
    }

    /** Shared renderer gesture state drives contact capture; null cancels without throwing. */
    public void stepHandPinch(float seconds,float[] hand,boolean down) {
        float dt=Float.isFinite(seconds)?clamp(seconds,0,MAX_FRAME):0;
        if(markerHeld){dropMarker();handContactArmed=false;}
        if(!usable(hand)){
            track(null,dt);
            handContactArmed=false;
        }else if(!down){
            held=-1;pinching=false;activeFinger=0;handContactArmed=true;
        }else if(!pinching){
            pinching=true;
            activeFinger=8;
            if(handContactArmed) acquire(hand,HAND_CONTACT_TOLERANCE);
        }else if(held>=0){
            follow(hand,dt);
        }
        advance(dt);
    }

    /** Shape-exact candidate for UI feedback, using the same thumb/index midpoint and reach. */
    public int handPinchTarget(float[] hand){
        if(!usable(hand))return -1;
        return handContactTarget((hand[12]+hand[24])*.5f,(hand[13]+hand[25])*.5f,(hand[14]+hand[26])*.5f);
    }

    public int handContactTarget(float x,float y,float z){
        return chooseCube(x,y,z,HAND_CONTACT_TOLERANCE);
    }

    private void advance(float dt) {
        accumulator+=dt;
        for(int i=0;i<9&&accumulator>=H;i++){
            integrate();
            updateRangeEvidence();
            accumulator-=H;
        }
    }

    /** World-space ray acquisition, then translate using the tracked card movement. */
    public void stepMarker(float seconds,float x,float y,float z,float eyeX,float eyeY,float eyeZ,boolean down,boolean edge) {
        float dt=Float.isFinite(seconds)?clamp(seconds,0,MAX_FRAME):0;
        if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)){
            dropMarker();
        }else if(!down){
            if(markerHeld){markerHeld=false;held=-1;}
        }else if(edge&&!markerHeld){
            track(null,dt);
            held=markerTarget(x,y,z,eyeX,eyeY,eyeZ);
            if(held>=0){
                    Cube c=cubes[held];markerHeld=true;
                    offsetX=c.x-x;offsetY=c.y-y;offsetZ=c.z-z;
                    c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0;
            }
        }else if(markerHeld&&held>=0){
            Cube c=cubes[held];
            float px=c.x,py=c.y,pz=c.z;
            c.x=clamp(x+offsetX,-2.5f,2.5f);
            c.y=clamp(y+offsetY,FLOOR_Y+c.hy,1.7f);
            c.z=clamp(z+offsetZ,-3f,-.13f);
            if(onTable(c))c.y=Math.max(c.y,TABLE_Y+c.hy);
            if(dt>E){
                float a=clamp(dt*22,0,.62f);
                if(sq(c.x-px)+sq(c.y-py)+sq(c.z-pz)>.04f)c.vx=c.vy=c.vz=0f;
                else{
                    c.vx=mix(c.vx,clamp((c.x-px)/dt,-MAX_LINEAR,MAX_LINEAR),a);
                    c.vy=mix(c.vy,clamp((c.y-py)/dt,-MAX_LINEAR,MAX_LINEAR),a);
                    c.vz=mix(c.vz,clamp((c.z-pz)/dt,-MAX_LINEAR,MAX_LINEAR),a);
                }
            }
        }
        advance(dt);
    }
    public int markerTarget(float x,float y,float z,float eyeX,float eyeY,float eyeZ){
        float dx=x-eyeX,dy=y-eyeY,dz=z-eyeZ,l=length(dx,dy,dz);
        if(!(l>.01f))return -1;
        dx/=l;dy/=l;dz/=l;
        int target=-1;float best=Float.POSITIVE_INFINITY;
        for(int i=0;i<cubes.length;i++){
            if(!grabbable(i))continue;
            Cube c=cubes[i];
            float tx=c.x-eyeX,ty=c.y-eyeY,tz=c.z-eyeZ,t=tx*dx+ty*dy+tz*dz;
            if(t<=0f||t>2.1f)continue;
            float r=c.size*(c.sphere?.5f:.72f)+.014f;
            float d2=tx*tx+ty*ty+tz*tz-t*t;
            if(d2>r*r)continue;
            float hit=t-(float)Math.sqrt(Math.max(0f,r*r-d2));
            if(hit<best){best=hit;target=i;}
        }
        return target;
    }

    public void cancelInput(){dropMarker();track(null,0f);handContactArmed=false;}
    public void dropMarker(){
        if(markerHeld&&held>=0){Cube c=cubes[held];c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0f;held=-1;}
        markerHeld=false;
    }

    private static boolean usable(float[] h){
        if(h==null||h.length<63)return false;
        for(int i=0;i<63;i++) if(!Float.isFinite(h[i]))return false;
        return true;
    }
    private void track(float[] h,float dt) {
        if(!usable(h)){
            if(held>=0){
                Cube c=cubes[held];
                c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0;
            }
            held=-1;pinching=false;activeFinger=0;
            return;
        }
        // Thresholds adapt mildly to the tracked palm size; seal and release differ.
        float palmSize=distance(h,0,9);
        float close=clamp(palmSize*.28f,.016f,.033f), open=close*1.58f;
        float index=distance(h,4,8),middle=distance(h,4,12);
        if(pinching){
            float d=activeFinger==8?index:middle;
            if(d>open){
                // Do not switch fingers mid-grasp or re-acquire before a new close.
                held=-1;pinching=false;activeFinger=0;
                return;
            }
        }else{
            if(index>close&&middle>close)return;
            activeFinger=index<=middle?8:12;
            pinching=true;
            acquire(h,.085f); // Legacy internal gesture adapter.
            return;
        }
        follow(h,dt);
    }
    private void acquire(float[] h,float tolerance){
        if(!palmFrame(h,palm))return;
        anchor(h);
        held=chooseCube(anchorX,anchorY,anchorZ,tolerance);
        if(held<0)return;
        Cube c=cubes[held];
        float dx=c.x-anchorX,dy=c.y-anchorY,dz=c.z-anchorZ;
        offsetX=palm[0]*dx+palm[1]*dy+palm[2]*dz;
        offsetY=palm[4]*dx+palm[5]*dy+palm[6]*dz;
        offsetZ=palm[8]*dx+palm[9]*dy+palm[10]*dz;
        inverseProduct(localRotation,palm,c.rotation);
        c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0;
    }
    private void follow(float[] h,float dt){
        if(held<0||!palmFrame(h,palm))return;
        anchor(h);
        Cube c=cubes[held];
        float px=c.x,py=c.y,pz=c.z;
        System.arraycopy(c.rotation,0,oldRotation,0,16);
        product(c.rotation,palm,localRotation);
        extents(c);
        c.x=clamp(anchorX+palm[0]*offsetX+palm[4]*offsetY+palm[8]*offsetZ,-2.5f,2.5f);
        c.y=clamp(anchorY+palm[1]*offsetX+palm[5]*offsetY+palm[9]*offsetZ,FLOOR_Y+c.hy,1.7f);
        c.z=clamp(anchorZ+palm[2]*offsetX+palm[6]*offsetY+palm[10]*offsetZ,-3f,-.13f);
        if(onTable(c))c.y=Math.max(c.y,TABLE_Y+c.hy);
        if(dt>E){
            float a=clamp(dt*26f,0f,.72f);
            // A large jump is a reacquisition, not a velocity impulse.
            if(sq(c.x-px)+sq(c.y-py)+sq(c.z-pz)>.055f){
                c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0;
                return;
            }
            c.vx=mix(c.vx,clamp((c.x-px)/dt,-MAX_LINEAR,MAX_LINEAR),a);
            c.vy=mix(c.vy,clamp((c.y-py)/dt,-MAX_LINEAR,MAX_LINEAR),a);
            c.vz=mix(c.vz,clamp((c.z-pz)/dt,-MAX_LINEAR,MAX_LINEAR),a);
            float wx=0,wy=0,wz=0;
            for(int i=0;i<12;i+=4){
                wx+=oldRotation[i+1]*c.rotation[i+2]-oldRotation[i+2]*c.rotation[i+1];
                wy+=oldRotation[i+2]*c.rotation[i]-oldRotation[i]*c.rotation[i+2];
                wz+=oldRotation[i]*c.rotation[i+1]-oldRotation[i+1]*c.rotation[i];
            }
            c.wx=mix(c.wx,clamp(.5f*wx/dt,-MAX_ANGULAR,MAX_ANGULAR),a);
            c.wy=mix(c.wy,clamp(.5f*wy/dt,-MAX_ANGULAR,MAX_ANGULAR),a);
            c.wz=mix(c.wz,clamp(.5f*wz/dt,-MAX_ANGULAR,MAX_ANGULAR),a);
        }
    }
    private void anchor(float[] h){
        int i=activeFinger*3;
        anchorX=(h[12]+h[i])*.5f;
        anchorY=(h[13]+h[i+1])*.5f;
        anchorZ=(h[14]+h[i+2])*.5f;
    }
    private int chooseCube(float anchorX,float anchorY,float anchorZ,float reach){
        int chosen=-1;
        float best=Float.POSITIVE_INFINITY, maxDistance=reach*reach;
        for(int i=0;i<cubes.length;i++){
            if(!grabbable(i))continue;
            Cube c=cubes[i];
            float dx=anchorX-c.x,dy=anchorY-c.y,dz=anchorZ-c.z;
            float half=c.size*.5f;
            // Exact point-to-oriented-box distance; don't grab the AABB's empty corners.
            float x=Math.max(0,Math.abs(c.rotation[0]*dx+c.rotation[1]*dy+c.rotation[2]*dz)-half);
            float y=Math.max(0,Math.abs(c.rotation[4]*dx+c.rotation[5]*dy+c.rotation[6]*dz)-half);
            float z=Math.max(0,Math.abs(c.rotation[8]*dx+c.rotation[9]*dy+c.rotation[10]*dz)-half);
            float d=x*x+y*y+z*z;
            if(c.sphere){
                float distance=Math.max(0,length(dx,dy,dz)-half);
                d=distance*distance;
            }
            if(!Float.isFinite(d)||d>maxDistance)continue;
            d+=.001f*(dx*dx+dy*dy+dz*dz);
            if(d<best){best=d; chosen=i;}
        }
        return chosen;
    }
    private void integrate(){
        for(int i=0;i<cubes.length;i++) {
            if(i==held||!isBodyActive(i))continue;
            Cube c=cubes[i];
            float beforeBase=c.y-c.hy;
            if(gravity)c.vy-=9.1f*H;
            c.x+=c.vx*H; c.y+=c.vy*H; c.z+=c.vz*H;
            c.vx*=.9992f;c.vz*=.9992f;
            spin(c);
            support(c,beforeBase);
            if(Math.abs(c.x)>3f||c.z < -3.5f||c.z>.25f){
                if(isRangeBall(i)){respawnRangeBall();continue;}
                if(isRangeTarget(i)){c.x=rangeX[i];c.y=FLOOR_Y+c.hy;c.z=rangeZ[i];c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0;continue;}
                c.x=START_X[i];c.y=TABLE_Y+.18f;c.z=START_Z[i];
                c.vx=c.vy=c.vz=c.wx=c.wy=c.wz=0;
                identity(c.rotation);extents(c);
            }
        }
        // Repeat cheap pair resolution; this stabilizes small stacks at low iteration count.
        for(int pass=0;pass<2;pass++) for(int i=0;i<cubes.length;i++) if(isBodyActive(i)) for(int j=i+1;j<cubes.length;j++) if(isBodyActive(j))collide(i,j);
        for(int i=0;i<cubes.length;i++){
            if(i==held||!isBodyActive(i))continue;
            Cube c=cubes[i];
            float deck=FLOOR_Y;
            if(onTable(c)&&c.y>TABLE_Y)deck=TABLE_Y;
            if(c.y-c.hy<deck){ c.y=deck+c.hy;if(c.vy<0)c.vy=0; }
        }
    }
    private static void extents(Cube c){
        float r=c.size*.5f;float[] m=c.rotation;
        if(c.sphere){c.hx=c.hy=c.hz=r;return;}
        c.hx=r*(Math.abs(m[0])+Math.abs(m[4])+Math.abs(m[8]));
        c.hy=r*(Math.abs(m[1])+Math.abs(m[5])+Math.abs(m[9]));
        c.hz=r*(Math.abs(m[2])+Math.abs(m[6])+Math.abs(m[10]));
    }
    private static boolean onTable(Cube c){
        return Math.abs(c.x-TABLE_X)<TABLE_WIDTH*.5f && Math.abs(c.z-TABLE_Z)<TABLE_DEPTH*.5f;
    }
    private static void support(Cube c,float beforeBase){
        float deck=(onTable(c)&&beforeBase>=TABLE_Y-.012f)?TABLE_Y:FLOOR_Y;
        if(c.y-c.hy>=deck)return;
        c.y=deck+c.hy;
        if(c.vy<0)c.vy=c.vy<-.58f?-c.vy*(c.sphere?.76f:.24f):0;
        c.vx*=.974f;c.vz*=.974f;
        c.wx*=.932f;c.wy*=.955f;c.wz*=.932f;
    }
    private void spin(Cube c){
        float speed=length(c.wx,c.wy,c.wz);
        if(speed<.035f){c.wx=c.wy=c.wz=0;return;}
        float x=c.wx/speed,y=c.wy/speed,z=c.wz/speed;
        float a=speed*H;
        float sin=(float)Math.sin(a),cos=(float)Math.cos(a),t=1-cos;
        identity(increment);
        increment[0]=cos+x*x*t;increment[1]=y*x*t+z*sin;increment[2]=z*x*t-y*sin;
        increment[4]=x*y*t-z*sin;increment[5]=cos+y*y*t;increment[6]=z*y*t+x*sin;
        increment[8]=x*z*t+y*sin;increment[9]=y*z*t-x*sin;increment[10]=cos+z*z*t;
        product(rotated,increment,c.rotation);
        System.arraycopy(rotated,0,c.rotation,0,16);
        c.wx*=.996f;c.wy*=.996f;c.wz*=.996f;
        extents(c);
    }
    private void collide(int ai,int bi){
        Cube a=cubes[ai], b=cubes[bi];
        float ma=ai==held?0:a.invMass, mb=bi==held?0:b.invMass;
        float dx=b.x-a.x,dy=b.y-a.y,dz=b.z-a.z;
        float ox=a.hx+b.hx-Math.abs(dx),oy=a.hy+b.hy-Math.abs(dy),oz=a.hz+b.hz-Math.abs(dz);
        if(ox<=0||oy<=0||oz<=0)return;
        float nx=0,ny=0,nz=0,overlap;
        if(a.sphere&&b.sphere){
            float distance=length(dx,dy,dz), min=a.hx+b.hx;
            if(distance>=min)return;
            overlap=min-distance;
            if(distance<E) nx=1;
            else { nx=dx/distance; ny=dy/distance; nz=dz/distance; }
        }
        else if(oy<=ox&&oy<=oz){ny=dy<0?-1:1;overlap=oy;}
        else if(ox<=oz){nx=dx<0?-1:1;overlap=ox;}
        else{nz=dz<0?-1:1;overlap=oz;}
        float inv=1f/(ma+mb);
        float sep=Math.max(0,overlap-.0004f)*.90f*inv;
        a.x-=nx*sep*ma;a.y-=ny*sep*ma;a.z-=nz*sep*ma;
        b.x+=nx*sep*mb;b.y+=ny*sep*mb;b.z+=nz*sep*mb;
        float rel=(b.vx-a.vx)*nx+(b.vy-a.vy)*ny+(b.vz-a.vz)*nz;
        if(rel>=0)return;
        noteRangeImpact(ai,bi,-rel);
        float j=-rel*(rel<-.55f?(a.sphere||b.sphere?1.58f:1.17f):1f)*inv;
        a.vx-=nx*j*ma;a.vy-=ny*j*ma;a.vz-=nz*j*ma;
        b.vx+=nx*j*mb;b.vy+=ny*j*mb;b.vz+=nz*j*mb;
    }
    private void noteRangeImpact(int a,int b,float speed){
        if(rangeTargetCount==0)return;
        if(speed>.22f){
            if(isRangeBall(a)&&held!=a&&isRangeTarget(b))rangeImpact[b]=.8f;
            if(isRangeBall(b)&&held!=b&&isRangeTarget(a))rangeImpact[a]=.8f;
        }
        if(speed>.095f&&isRangeTarget(a)&&isRangeTarget(b)){
            float propagated=Math.max(rangeImpact[a],rangeImpact[b]);
            if(propagated>0f)rangeImpact[a]=rangeImpact[b]=propagated;
        }
    }

    private void updateRangeEvidence(){
        if(rangeTargetCount==0)return;
        Cube ball=cubes[RANGE_BALL];
        float speed2=sq(ball.vx)+sq(ball.vy)+sq(ball.vz);
        if(held==RANGE_BALL){
            rangeBallThrown=false; rangeBallSleep=0f;
        }else{
            if(speed2>sq(.30f)||sq(ball.x)+sq(ball.z+.244f)>sq(.075f))rangeBallThrown=true;
            if(rangeBallThrown&&speed2<sq(.07f))rangeBallSleep+=H;
            else rangeBallSleep=0f;
        }
        for(int i=0;i<rangeTargetCount;i++){
            if(rangeDown[i]||rangeImpact[i]<=0f)continue;
            Cube c=cubes[i];
            float moved=sq(c.x-rangeX[i])+sq(c.z-rangeZ[i]);
            if(moved>sq(.043f)||c.y<rangeY[i]-.027f)rangeDown[i]=true;
            rangeImpact[i]-=H;
        }
    }

    static boolean palmFrame(float[] h,float[] m){
        // Pinky MCP to index MCP, then wrist to middle MCP orthogonalized against it.
        float x0=h[15]-h[51],x1=h[16]-h[52],x2=h[17]-h[53];
        float len=length(x0,x1,x2);if(!Float.isFinite(len)||len<.003f)return false;
        x0/=len;x1/=len;x2/=len;
        float y0=h[27]-h[0],y1=h[28]-h[1],y2=h[29]-h[2],d=x0*y0+x1*y1+x2*y2;
        y0-=x0*d;y1-=x1*d;y2-=x2*d;
        len=length(y0,y1,y2);if(!Float.isFinite(len)||len<.003f)return false;
        y0/=len;y1/=len;y2/=len;
        identity(m);
        m[0]=x0;m[1]=x1;m[2]=x2;m[4]=y0;m[5]=y1;m[6]=y2;
        m[8]=x1*y2-x2*y1;m[9]=x2*y0-x0*y2;m[10]=x0*y1-x1*y0;
        return true;
    }
    static void inverseProduct(float[] out,float[] a,float[] b){
        identity(out);
        for(int j=0;j<12;j+=4)for(int i=0;i<3;i++) {int k=i*4;out[j+i]=a[k]*b[j]+a[k+1]*b[j+1]+a[k+2]*b[j+2];}
    }
    static void product(float[] out,float[] a,float[] b){
        identity(out);
        for(int j=0;j<12;j+=4)for(int i=0;i<3;i++)out[j+i]=a[i]*b[j]+a[i+4]*b[j+1]+a[i+8]*b[j+2];
    }
    static void identity(float[] m){
        for(int i=0;i<16;i++)m[i]=0;
        m[0]=m[5]=m[10]=m[15]=1;
    }
    private static float distance(float[] h,int a,int b){a*=3;b*=3;return length(h[a]-h[b],h[a+1]-h[b+1],h[a+2]-h[b+2]);}
    private static float length(float x,float y,float z){return (float)Math.sqrt(x*x+y*y+z*z);}
    private static float sq(float x){return x*x;}
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    private static float clamp(float x,float lo,float hi){return Math.max(lo,Math.min(hi,x));}
}
