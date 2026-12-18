package ru.cardboard.hands;

final class PhoneViewportTest {
    private static int checks;
    private static void test(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}

    private static void fit(PhoneViewport p,int w,int h,int x,int y,int vw,int vh) {
        p.fit(w,h);
        test(p.x==x&&p.y==y&&p.w==vw&&p.h==vh,"fit "+w+"x"+h);
        test(p.x>=0&&p.y>=0&&p.x+p.w<=w&&p.y+p.h<=h,"inside surface");
        test(w-p.w-2*p.x<=1&&h-p.h-2*p.y<=1,"centered to within one pixel");
        test(Math.abs(p.h*16-p.w*9)<16,"16:9 rounding");
    }

    private static void testPointer(PhoneViewport p,float fov){
        p.fit(2400,1080);
        float[] eye={1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1},view=new float[16];
        VRSpatial.eyeView(view,eye,0);
        test(view[12]==0&&view[13]==0&&view[14]==0,"single centered cyclopean view");
        float z=-.27f;
        float halfH=-z*(float)Math.tan(Math.toRadians(fov*.5f));
        float halfW=halfH*p.aspect();
        float k=VRSpatial.panelScale(z,fov,p.aspect());
        float[] hit=new float[2];
        for(int i=0;i<LibraryLayout.COUNT;i++){
            float x=LibraryLayout.x(i)*k,y=LibraryLayout.y(i)*k;
            float sx=p.x+p.w*.5f*(1+x/halfW),sy=p.y+p.h*.5f*(1+y/halfH);
            test(sx>p.x&&sx<p.x+p.w&&sy>p.y&&sy<p.y+p.h,"library button visible at "+fov+" degrees");
            float aimX=((sx-p.x)*2f/p.w-1f)*halfW;
            float aimY=((sy-p.y)*2f/p.h-1f)*halfH;
            test(VRSpatial.projectPointer(hit,eye,eye,z,aimX*.6f,aimY*.6f,z*.6f)
                &&LibraryLayout.target(hit[0],hit[1],k)==i,"rendered button matches world pointer "+i);
        }
    }

    public static void main(String[] args){
        PhoneViewport p=new PhoneViewport();
        fit(p,1920,1080,0,0,1920,1080);
        fit(p,2400,1080,240,0,1920,1080);
        fit(p,2340,1080,210,0,1920,1080);
        fit(p,1280,960,0,120,1280,720);
        fit(p,2401,1081,240,0,1921,1081);
        p.fit(0,0);
        test(Float.isFinite(p.aspect()),"transient zero size");
        for(float fov:new float[]{45,66,100})testPointer(p,fov);
        System.out.println("PASS "+checks+" phone viewport, mono pose and Library aim checks");
    }
}
