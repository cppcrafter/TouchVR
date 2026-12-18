package ru.cardboard.hands;

public final class OkPoseTest {
    private static int checks;
    public static void main(String[] args) {
        float[] ok=pose();
        check(OkPose.matches(ok,false),"formed OK");
        check(!OkPose.released(ok),"latched OK");
        float[] fist=pose();
        for(int base=9;base<=17;base+=4) curl(fist,base);
        check(!OkPose.matches(fist,false),"closed fist even when tips touch");
        check(!OkPose.matches(fist,true),"closed fist does not pass holding hysteresis");
        check(!OkPose.released(fist),"touching fist cannot rearm");
        float[] casual=pose();
        curl(casual,17);
        check(!OkPose.matches(casual,false),"incidental pinch with curled pinky");
        float[] normal=pose();
        set(normal,8,-.027f,.14f,.0f);
        check(OkPose.released(normal),"separation rearms");
        check(!OkPose.matches(normal,false),"separated tips/open hand");
        float[] straight=pose();
        set(straight,6,-.026f,.11f,0);set(straight,7,-.026f,.127f,0);
        set(straight,8,-.026f,.14f,0);set(straight,4,-.026f,.139f,0);
        check(!OkPose.matches(straight,false),"touching thumb without index curl");
        float[] aroundGap=pose();
        set(aroundGap,4,.005f,.095f,0);
        check(!OkPose.matches(aroundGap,false)&&OkPose.matches(aroundGap,true),"candidate tip-gap hysteresis");
        check(OkPose.matches(transform(ok,.47f),false),"small hand with rotation and translation");
        check(OkPose.matches(transform(ok,1.8f),false),"large hand with rotation and translation");
        check(!OkPose.matches(transform(fist,1.8f),true),"rotated camera-basis fist");
        float[] noisy=pose();
        for(int i=0;i<63;i++)noisy[i]+=(float)Math.sin(i*2.77)*.0018f;
        check(OkPose.matches(noisy,false),"minor tracking noise");
        float[] narrow=pose();
        for(int i=0;i<63;i+=3)narrow[i]*=.72f;
        check(OkPose.matches(narrow,false),"narrower palm proportions");
        float[] mangled=pose();mangled[26]=Float.NaN;
        check(!OkPose.matches(mangled,false)&&!OkPose.released(mangled),"invalid samples");
        check(!OkPose.matches(new float[63],true)&&!OkPose.released(null),"degenerate palm and tracking loss");
        System.out.println("OK pose: "+checks+" tests passed");
    }

    private static void check(boolean ok,String name) {
        if(!ok)throw new AssertionError(name);
        checks++;
    }
    private static void set(float[] p,int id,float x,float y,float z) {
        p[id*3]=x;p[id*3+1]=y;p[id*3+2]=z;
    }
    private static float[] pose(){
        float[] p=new float[63];
        set(p,0,0,0,0);
        set(p,1,-.032f,.02f,0);set(p,2,-.045f,.047f,0);set(p,3,-.04f,.072f,0);set(p,4,-.017f,.095f,0);
        set(p,5,-.026f,.078f,0);set(p,6,-.037f,.109f,0);set(p,7,-.027f,.122f,0);set(p,8,-.017f,.095f,.001f);
        for(int base=9;base<=17;base+=4){
            float x=(base-9)*.008f;
            float y=.083f-(base-9)*.0017f;
            for(int k=0;k<4;k++)set(p,base+k,x+k*.0025f,y+k*.021f,0);
        }
        return p;
    }
    private static void curl(float[] p,int base){
        float x=p[base*3],y=p[base*3+1];
        set(p,base+1,x,y+.013f,.014f);set(p,base+2,x,y+.004f,.027f);set(p,base+3,x,y-.009f,.010f);
    }
    private static float[] transform(float[] p,float scale) {
        float[] out=new float[63];
        for(int i=0;i<63;i+=3){
            float x=p[i]*scale,y=p[i+1]*scale,z=p[i+2]*scale;
            out[i]=.18f+.6f*x-.8f*z;
            out[i+1]=-.46f+y;
            out[i+2]=-.3f+.8f*x+.6f*z;
        }
        return out;
    }
}
