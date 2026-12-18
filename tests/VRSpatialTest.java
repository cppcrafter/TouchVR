package ru.cardboard.hands;

public final class VRSpatialTest {
    public static void main(String[] args) {
        float[] p={0,0,-1,0,0,1,0,0,1,0,0,0,.30f,-.08f,-.28f,1};
        float[] v=new float[16],hand=new float[3];
        VRSpatial.transformJoints(hand,p,new float[]{.02f,.04f,-.4f});
        near(hand[0],-.10f);
        near(hand[1],-.04f);
        near(hand[2],-.30f);
        for(int axis=0;axis<3;axis++)
            near(VRSpatial.panelCoordinate(p,axis,hand[0],hand[1],hand[2]),new float[]{.02f,.04f,-.4f}[axis]);
        VRSpatial.eyeView(v,p,.031f);
        float[] eye=new float[3];
        VRSpatial.transformJoints(eye,v,hand);
        near(eye[0],-.011f);
        near(eye[1],.04f);
        near(eye[2],-.4f);
        for (int i=3;i<=11;i+=4) near(v[i],0);
        float[] inv={0,0,1,0,0,1,0,0,-1,0,0,0,0,0,0,1};
        VRSpatial.translationInReference(p,inv,.4f,.1f,-.2f);
        near(p[12],.2f);
        near(p[13],.1f);
        near(p[14],.4f);
        System.out.println("PASS: 6DoF recenter translation, hand transform, world-anchored panel hit and stereo eye inverse");
    }
    private static void near(float a,float b) {
        if(Math.abs(a-b)>1e-5f)throw new AssertionError(a+" != "+b);
    }
}
