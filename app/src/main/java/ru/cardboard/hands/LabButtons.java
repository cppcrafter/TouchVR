package ru.cardboard.hands;

/** World-space momentary switches; no screen ray or gesture is involved. */
public final class LabButtons {
    public static final int RESET=0, GRAVITY=1, COUNT=2;
    public static final float BASE=.073f, CAP=.060f, CAP_HEIGHT=.011f, TRAVEL=.013f;
    private static final float REST_TOP=SimplePhysicsEngine.TABLE_Y+.040f;
    private static final float PRESS=REST_TOP-TRAVEL*.80f, RELEASE=REST_TOP+.004f;
    private final boolean[] armed=new boolean[COUNT], latched=new boolean[COUNT];
    private final float[] depth=new float[COUNT];
    private boolean reservesGrab;
    public static float x(int i){return i==RESET?-.087f:.087f;}
    public static float z(int i){return -.247f;}
    public float centerY(int i){return REST_TOP-CAP_HEIGHT*.5f-depth[i];}
    public boolean reservesGrab(){return reservesGrab;}
    public int update(float[] hand){
        reservesGrab=false;
        int releasedAction=-1;
        final int index=24; // Index fingertip, packed XYZ, as rendered in the scene.
        final boolean valid=hand!=null&&hand.length>index+2&&Float.isFinite(hand[index])&&Float.isFinite(hand[index+1])&&Float.isFinite(hand[index+2]);
        for(int i=0;i<COUNT;i++){
            float y=valid?hand[index+1]:Float.NEGATIVE_INFINITY;
            boolean over=valid&&Math.abs(hand[index]-x(i))<=CAP*.5f+.006f&&Math.abs(hand[index+2]-z(i))<=CAP*.5f+.006f;
            if(!over||y<SimplePhysicsEngine.TABLE_Y-.025f){
                armed[i]=false;latched[i]=false;depth[i]=0;continue;
            }
            boolean near=y<=REST_TOP+.060f;
            reservesGrab|=near;
            if(!near){armed[i]=false;latched[i]=false;depth[i]=0;continue;}
            if(y>=RELEASE){armed[i]=true;latched[i]=false;}
            depth[i]=armed[i]||latched[i]?Math.max(0,Math.min(TRAVEL,REST_TOP-y)):0;
            if(armed[i]&&!latched[i]&&y<=PRESS){
                latched[i]=true;
                releasedAction=i;
            }
        }
        return releasedAction;
    }
}
