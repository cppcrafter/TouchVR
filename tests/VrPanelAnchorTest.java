package ru.cardboard.hands;
final class VrPanelAnchorTest {
    private static void verify(boolean ok,String s){if(!ok)throw new AssertionError(s);}
    private static float[] yaw(float degrees) {
        float c=(float)Math.cos(Math.toRadians(degrees)),s=(float)Math.sin(Math.toRadians(degrees));
        return new float[]{c,0,-s,0,0,1,0,0,s,0,c,0,0,0,0,1};
    }
    public static void main(String[] args) {
        float[] panel=new float[16],head=yaw(0),rotated=yaw(26),eye=new float[16],hit=new float[2];
        VRSpatial.anchorPanel(panel,head);
        head[0]=.5f;
        verify(panel[0]==1f,"capture must own pose memory");
        VRSpatial.eyeView(eye,rotated,0);
        float x=eye[8]*-.27f;
        verify(Math.abs(x)>.11f,"turn moves anchored window across view");
        verify(VRSpatial.projectPointer(hit,panel,rotated,-.27f,0,0,-.45f)&&Math.abs(hit[0])<.0001f,"hit tests target anchored face after turn");
        VRSpatial.anchorPanel(panel,rotated);
        verify(Math.abs(panel[0]-(float)Math.cos(Math.toRadians(26)))<1e-6,"explicit reopen anchors at a new gaze");
        float scale45=VRSpatial.panelScale(-.27f,45,1f),scale100=VRSpatial.panelScale(-.27f,100,1f);
        verify(scale100>scale45,"FOV compensates sizing");
        for(float aspect:new float[]{.72f,1.0f,1.3f})for(float fov:new float[]{45,66,100}){
            float h=.27f*(float)Math.tan(Math.toRadians(fov*.5f)),k=VRSpatial.panelScale(-.27f,fov,aspect);
            verify(.340f*k<2*h*aspect*.78f&&.248f*k<2*h*.75f,"visible breathing room");
        }
        VrWindowPose b=new VrWindowPose();b.move(0,0,-.41f,1);b.move(.04f,.03f,-.36f,1);
        float z=b.z;b.center();
        verify(b.x==0&&b.y==0&&b.z==z,"recenter browser position while retaining depth");
        System.out.println("PASS 15 VR panel anchor, FOV, hit and recenter checks");
    }
}
