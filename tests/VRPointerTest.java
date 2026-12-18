package ru.cardboard.hands;

/** Pure analytic cases for the finger-to-UI ray; no GLES calls. */
public final class VRPointerTest {
    private static float[] identity(){
        float[] m=new float[16];
        m[0]=m[5]=m[10]=m[15]=1;return m;
    }
    private static void hit(float[] panel,float[] camera,float x,float y,float z,float wantedX,float wantedY){
        float[] uv=new float[2];
        if(!VRSpatial.projectPointer(uv,panel,camera,-.43f,x,y,z))throw new AssertionError("missing hit");
        if(Math.abs(uv[0]-wantedX)>1e-5||Math.abs(uv[1]-wantedY)>1e-5)
            throw new AssertionError("wrong ray projection "+uv[0]+" "+uv[1]);
    }
    public static void main(String[] argv){
        float[] identity=identity(), panel=identity(), camera=identity();
        hit(identity,camera,.10f,.05f,-.21f,.2047619f,.10238095f);
        hit(identity,camera,.20f,.10f,-.42f,.2047619f,.10238095f);
        panel[12]=.06f;panel[13]=-.03f;
        hit(panel,camera,0,0,-.29f,-.06f,.03f);
        panel=identity();panel[12]=.6f;panel[13]=.2f;panel[14]=-.8f;
        camera[12]=.6f;camera[13]=.2f;camera[14]=-.8f;
        hit(panel,camera,.64f,.24f,-1.2f,.043f,.043f);
        if(VRSpatial.projectPointer(new float[2],identity,identity,-.43f,0,0,.5f))throw new AssertionError("behind camera");
        if(VRSpatial.projectPointer(new float[2],identity,identity,-.43f,1,0,0))throw new AssertionError("parallel ray");
        System.out.println("VR cursor ray: 6 tests passed");
    }
}
