package ru.cardboard.hands;
final class DockCameraTest {
    static int checks;
    static void req(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        for(float aspect:new float[]{.70f,.89f,1.12f,16f/9f})for(float fov:new float[]{45f,65f,100f}){
            float k=VRSpatial.panelScale(-.27f,fov,aspect),visibleY=.27f*(float)Math.tan(Math.toRadians(fov*.5f));
            for(int i=0;i<LibraryLayout.COUNT;i++){
                float x=LibraryLayout.x(i),y=LibraryLayout.y(i),w=LibraryLayout.width(i),h=LibraryLayout.height(i);
                req((Math.abs(x)+w*.5f)*k<visibleY*aspect&&(Math.abs(y)+h*.5f)*k<visibleY,"dock fits in view "+i);
                req(LibraryLayout.target(x*k,y*k,k)==i,"target follows icon "+i);
                req(!WindowGrip.hit(0,x,y),"window drag and app do not overlap "+i);
            }
        }
        for(int i=0;i<CameraMenu.COUNT;i++){
            req(CameraMenu.target(CameraMenu.x(i),CameraMenu.y(i))==i,"camera action");
            req(!WindowGrip.hit(4,CameraMenu.x(i),CameraMenu.y(i)),"camera row vs grip");
        }
        req(CameraMenu.target(-.29f,.08f)==-1,"empty space can place camera");
        req(LibraryLayout.isTile(LibraryLayout.CAMERA)&&LibraryLayout.icon(LibraryLayout.CAMERA)==25,"camera icon on dock");
        System.out.println("PASS "+checks+" dock geometry, panel and sightline checks");
    }
}
