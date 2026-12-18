package ru.cardboard.hands;

/** Fixed world-space movable words. No gravity, velocity, smoothing or Android state. */
public final class FloatingErrors {
    public static final int COUNT=5;
    public static final float WIDTH=.145f, HEIGHT=.039f, DEPTH=.019f;
    private static final float REACH=.024f;
    private final boolean[] active=new boolean[COUNT];
    private final float[] x=new float[COUNT],y=new float[COUNT],z=new float[COUNT];
    private final float[][] orientation=new float[COUNT][16];
    private final float[] palm=new float[16], relative=new float[16];
    private final float[] acceptedPalm=new float[16], suspectPalm=new float[16];
    private boolean hasPalm, hasSuspectPalm;
    private float gripX,gripY,gripZ;
    private int held=-1, source;
    public FloatingErrors(){for(float[] matrix:orientation)SimplePhysicsEngine.identity(matrix);}
    /** Column-major rigid rotation only; do not modify the returned backing array. */
    public float[] rotation(int i){return orientation[i];}
    private float dx,dy,dz;
    public boolean active(int i){return i>=0&&i<COUNT&&active[i];}
    public float x(int i){return x[i];}
    public float y(int i){return y[i];}
    public float z(int i){return z[i];}
    public int heldIndex(){return held;}
    public void release(){held=-1;source=0;hasPalm=false;hasSuspectPalm=false;}
    public void clear(){release();for(int i=0;i<COUNT;i++)active[i]=false;}

    /** Spawn in front of the eye, using fixed-world forward if no direction is given. */
    public int spawn(float eyeX,float eyeY,float eyeZ){return spawn(eyeX,eyeY,eyeZ,0f,0f,-1f);}

    /** Direction is the camera's horizontal world-forward vector. Words stay world-aligned. */
    public int spawn(float eyeX,float eyeY,float eyeZ,float forwardX,float forwardY,float forwardZ){
        if(!finite(eyeX,eyeY,eyeZ)||!finite(forwardX,forwardY,forwardZ))return -1;
        int slot=0;
        while(slot<COUNT&&active[slot])slot++;
        if(slot==COUNT)return -1;
        float horizontal=(float)Math.hypot(forwardX,forwardZ);
        if(horizontal<.0001f){forwardX=0;forwardZ=-1;}else{forwardX/=horizontal;forwardZ/=horizontal;}
        for(int candidate=0;candidate<15;candidate++){
            int col=candidate%3,row=candidate/3;
            float side=(col==0?0:((col+1)/2)*(col%2==0?1:-1))*.182f;
            float raise=(row==0?0:((row+1)/2)*(row%2==0?1:-1))*.084f;
            float cx=eyeX+forwardX*.48f-forwardZ*side;
            float cy=eyeY-.070f+raise;
            float cz=eyeZ+forwardZ*.48f+forwardX*side;
            boolean clear=true;
            for(int i=0;i<COUNT;i++)if(active[i]&&Math.abs(x[i]-cx)<WIDTH+.029f
                &&Math.abs(y[i]-cy)<HEIGHT+.022f&&Math.abs(z[i]-cz)<DEPTH+.039f){clear=false;break;}
            if(!clear)continue;
            SimplePhysicsEngine.identity(orientation[slot]);active[slot]=true;x[slot]=cx;y[slot]=cy;z[slot]=cz;
            return slot;
        }
        return -1;
    }

    public int touchTarget(float px,float py,float pz){
        if(!finite(px,py,pz))return -1;
        int best=-1;
        float bestScore=Float.POSITIVE_INFINITY;
        for(int i=0;i<COUNT;i++)if(active[i]){
            float ox=px-x[i],oy=py-y[i],oz=pz-z[i];
            float[] m=orientation[i];
            float ax=Math.abs(m[0]*ox+m[1]*oy+m[2]*oz);
            float ay=Math.abs(m[4]*ox+m[5]*oy+m[6]*oz);
            float az=Math.abs(m[8]*ox+m[9]*oy+m[10]*oz);
            float a=Math.max(0,ax-WIDTH*.5f),b=Math.max(0,ay-HEIGHT*.5f),c=Math.max(0,az-DEPTH*.5f);
            float distance=a*a+b*b+c*c;
            if(distance>REACH*REACH)continue;
            float score=distance+.001f*(ax*ax+ay*ay+az*az);
            if(score<bestScore){bestScore=score;best=i;}
        }
        return best;
    }

    public int rayTarget(float px,float py,float pz,float ex,float ey,float ez){
        if(!finite(px,py,pz)||!finite(ex,ey,ez))return -1;
        float vx=px-ex,vy=py-ey,vz=pz-ez;
        float distance=(float)Math.sqrt(vx*vx+vy*vy+vz*vz);
        if(!Float.isFinite(distance)||distance<.001f)return -1;
        vx/=distance;vy/=distance;vz/=distance;
        int best=-1;float first=2.1f;
        for(int i=0;i<COUNT;i++)if(active[i]){
            float lo=0f,hi=first;
            for(int axis=0;axis<3;axis++){
                float[] m=orientation[i];
                int column=axis*4;
                float center=0f;
                float origin=m[column]*(ex-x[i])+m[column+1]*(ey-y[i])+m[column+2]*(ez-z[i]);
                float dir=m[column]*vx+m[column+1]*vy+m[column+2]*vz;
                float half=(axis==0?WIDTH:axis==1?HEIGHT:DEPTH)*.5f+.009f;
                if(Math.abs(dir)<.000001f){
                    if(Math.abs(origin-center)>half){lo=1;hi=0;break;}
                }else{
                    float a=(center-half-origin)/dir,b=(center+half-origin)/dir;
                    lo=Math.max(lo,Math.min(a,b));hi=Math.min(hi,Math.max(a,b));
                    if(lo>hi)break;
                }
            }
            if(lo<=hi&&lo<first){first=lo;best=i;}
        }
        return best;
    }

    public boolean updateTouch(float px,float py,float pz,boolean down,boolean edge){
        int target=down&&edge&&held<0?touchTarget(px,py,pz):-1;
        return update(1,px,py,pz,down,edge,target);
    }

    public boolean updateTouch(float px,float py,float pz,boolean down,boolean edge,float[] joints){
        int previous=held;
        if(!updateTouch(px,py,pz,down,edge))return false;
        if(joints==null||joints.length<63||!SimplePhysicsEngine.palmFrame(joints,palm)){
            // Reacquire the local palm basis later; keep the last orientation during loss.
            hasPalm=false;hasSuspectPalm=false;
            return true;
        }
        if(previous==held&&hasPalm&&frameTrace(acceptedPalm,palm)<.40f){
            // An edge-on MediaPipe sample can flip the palm normal. A one-frame flip cannot
            // move the visual orientation; if a new basis persists, rebase with no snap.
            if(!hasSuspectPalm||frameTrace(suspectPalm,palm)<2.65f){
                System.arraycopy(palm,0,suspectPalm,0,16);
                hasSuspectPalm=true;
                return true;
            }
            hasPalm=false;
        }
        hasSuspectPalm=false;
        if(previous!=held||!hasPalm){
            float ox=x[held]-px,oy=y[held]-py,oz=z[held]-pz;
            gripX=palm[0]*ox+palm[1]*oy+palm[2]*oz;
            gripY=palm[4]*ox+palm[5]*oy+palm[6]*oz;
            gripZ=palm[8]*ox+palm[9]*oy+palm[10]*oz;
            SimplePhysicsEngine.inverseProduct(relative,palm,orientation[held]);
            hasPalm=true;
        }else{
            dx=palm[0]*gripX+palm[4]*gripY+palm[8]*gripZ;
            dy=palm[1]*gripX+palm[5]*gripY+palm[9]*gripZ;
            dz=palm[2]*gripX+palm[6]*gripY+palm[10]*gripZ;
            x[held]=px+dx;y[held]=py+dy;z[held]=pz+dz;
            SimplePhysicsEngine.product(orientation[held],palm,relative);
        }
        System.arraycopy(palm,0,acceptedPalm,0,16);
        return true;
    }

    private static float frameTrace(float[] a,float[] b){
        return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]+a[4]*b[4]+a[5]*b[5]+a[6]*b[6]
            +a[8]*b[8]+a[9]*b[9]+a[10]*b[10];
    }

    public boolean updateRay(float px,float py,float pz,float ex,float ey,float ez,boolean down,boolean edge){
        if(!finite(ex,ey,ez)){release();return false;}
        int target=down&&edge&&held<0?rayTarget(px,py,pz,ex,ey,ez):-1;
        return update(2,px,py,pz,down,edge,target);
    }
    private boolean update(int mode,float px,float py,float pz,boolean down,boolean edge,int target){
        if(!down||!finite(px,py,pz)){release();return false;}
        if(held>=0){
            if(source!=mode){release();return false;}
            float nextX=px+dx,nextY=py+dy,nextZ=pz+dz;
            if(!finite(nextX,nextY,nextZ)){release();return false;}
            x[held]=nextX;y[held]=nextY;z[held]=nextZ;
            return true;
        }
        if(!edge||target<0)return false;
        held=target;source=mode;
        dx=x[held]-px;dy=y[held]-py;dz=z[held]-pz;
        return true;
    }
    private static boolean finite(float x,float y,float z){return Float.isFinite(x)&&Float.isFinite(y)&&Float.isFinite(z);}
}
