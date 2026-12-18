package ru.cardboard.hands;

public final class SpectatorCameraTest {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static void near(float v,float target){check(Math.abs(v-target)<.00001f,"got "+v+" expected "+target);}
    private static float[] head(){return new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};}
    private static float point(float[] m,int row,float x,float y,float z){
        return m[row]*x+m[4+row]*y+m[8+row]*z+m[12+row];
    }
    private static void frustum(float[] m,float x,float y,float z){
        float depth=-point(m,2,x,y,z);
        float yBound=depth*(float)Math.tan(Math.toRadians(SpectatorCamera.FOV_DEGREES*.5));
        check(depth>.035f&&depth<9,"depth");
        check(Math.abs(point(m,0,x,y,z))<yBound*16/9&&Math.abs(point(m,1,x,y,z))<yBound,"inside mono frustum");
    }
    public static void main(String[] args) {
        float[] h=head(),m=new float[16];
        SpectatorCamera c=new SpectatorCamera();
        check(c.view(m,h)&&c.isPlaced(),"default placement");
        near(point(m,0,c.x(),c.y(),c.z()),0);
        near(point(m,1,c.x(),c.y(),c.z()),0);
        near(point(m,2,c.x(),c.y(),c.z()),0);
        near(point(m,0,0,-.085f,-.20f),0);
        near(point(m,1,0,-.085f,-.20f),0);
        frustum(m,0,0,0);frustum(m,0,-.165f,-.35f);
        float[] original=m.clone();
        h[12]=.17f;h[13]=.05f;h[14]=-.10f;
        c.view(m,h);
        check(java.util.Arrays.equals(original,m),"station does not follow head");
        check(!c.place(h,h[12],h[13],h[14]),"reject collision");
        h=head();
        int[] parts={0},front={0};
        new VrAvatar().render(h,(at,sphere,sx,sy,sz,r,g,b)->{
            frustum(original,at[12],at[13],at[14]);
            if(at[14]<-.10f)front[0]++;
            parts[0]++;
        });
        check(parts[0]==8&&front[0]==4,"avatar and visor pieces visible in default camera");
        check(c.place(h,0,1.3f,-.20f),"straight-down camera supported");
        check(c.view(m,h),"custom camera");
        near(point(m,1,0,c.y(),c.z()),0);
        c.reset();
        check(!c.isPlaced()&&!c.view(m,null),"invalid reset input");
        System.out.println("Spectator camera fixed-view, mono-frustum, custom-placement and avatar checks passed");
    }
}
