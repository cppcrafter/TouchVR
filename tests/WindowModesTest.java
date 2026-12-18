package ru.cardboard.hands;
final class WindowModesTest {
    private static int n;
    static void check(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
    static float[] id(){return new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};}
    public static void main(String[] args){
        float z=-.27f;
        for(int mode:new int[]{0,1,3,4,5,6}){
            check(WindowGrip.hit(mode,0,WindowGrip.y(mode)),"grip is selectable mode "+mode);
            check(WindowGrip.y(mode)+WindowGrip.H*.5f<=.182001f,"fully visible top grip");
            check(!WindowGrip.hit(mode,0,0),"not a grip in content");
            for(float aspect:new float[]{.7f,1.05f,16f/9f})for(float fov:new float[]{45f,66f,100f}){
                float k=VRSpatial.panelScale(z,fov,aspect);
                float[] ray=new float[2],pose=id(),eye=id();
                HeldWindow drag=new HeldWindow();
                drag.grab(pose,0,0,-.45f,0,0,z);
                drag.moveFacing(pose,.07f,.03f,-.52f,0,0,0);
                drag.release();
                float localY=k*WindowGrip.y(mode);
                float x=pose[4]*localY+pose[8]*z+pose[12],y=pose[5]*localY+pose[9]*z+pose[13],w=pose[6]*localY+pose[10]*z+pose[14];
                check(VRSpatial.projectPointer(ray,pose,eye,z,x,y,w)&&WindowGrip.hit(mode,ray[0]/k,ray[1]/k),"render hit stays aligned after drag");
            }
        }
        check(!WindowGrip.hit(2,0,0),"browser uses its own title");
        check(!WindowGrip.hit(0,LibraryLayout.x(LibraryLayout.CAMERA),LibraryLayout.y(LibraryLayout.CAMERA)),"camera never taken for grip");
        check(SceneMenuLayout.target(true,0f,.052f)==1,"explicit ERROR list row");
        check(SceneMenuLayout.target(true,-.083f,.106f)==0&&SceneMenuLayout.target(true,.083f,.106f)==2,"back and clear are separate");
        System.out.println("PASS "+n+" window modes, transformed aiming, library and model controls");
    }
}
