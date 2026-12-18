package ru.cardboard.hands;

public final class HeldWindowTest {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static void eq(float a,float b){check(Math.abs(a-b)<.00001f,"got "+a+" expected "+b);}
    private static float[] ident(){return new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};}

    public static void main(String[] args) {
        HeldWindow h=new HeldWindow();
        float[] pose=ident();
        check(!h.move(pose,1,1,1,0,0,0),"idle");
        check(!h.grab(pose,Float.NaN,0,0),"reject invalid start");
        check(h.grab(pose,.2f,.1f,-.4f),"grab");
        check(!h.grab(pose,.3f,.1f,-.4f),"duplicate press");
        check(!h.move(pose,.2f,.1f,-.4f,.3f,0,0),"does not follow head");
        eq(pose[12],0);
        check(h.move(pose,.37f,.19f,-.53f,0,0,0),"diagonal");
        eq(pose[12],.17f);eq(pose[13],.09f);eq(pose[14],-.13f);
        check(h.move(pose,1,.18f,.68f,0,0,0),"around and behind head");
        eq(pose[12],.8f);eq(pose[14],1.08f);
        check(!h.move(pose,1,0,Float.POSITIVE_INFINITY,0,0,0),"reject invalid frame");
        eq(pose[14],1.08f);
        check(h.move(pose,30,0,0,0,0,0),"far clamp");
        eq((float)Math.sqrt(pose[12]*pose[12]+pose[13]*pose[13]+(pose[14]-.27f)*(pose[14]-.27f)),
            HeldWindow.MAX_DISTANCE);
        h.release();
        check(!h.isHeld()&&!h.move(pose,1,0,0,0,0,0),"release");
        float[] rotated={0,0,-1,0,0,1,0,0,1,0,0,0,0,0,0,1};
        check(h.grab(rotated,0,0,0,0,0,-.4f),"relatch rotated pane");
        check(h.move(rotated,.4f,0,0,0,0,0),"clamp actual local surface centre");
        eq(rotated[12],.4f-HeldWindow.MIN_DISTANCE);eq(rotated[8],1);eq(rotated[2],-1);
        check(h.move(rotated,.83f,0,0,0,0,0),"move through to far side");
        eq(rotated[12],.83f);
        h.release();
        float[] spin=ident();
        check(h.grab(spin,0,0,0), "facing grab");
        check(!h.moveFacing(spin,0,0,0,0,0,0), "facing starts without jump");
        check(h.moveFacing(spin,.4f,0,0,0,0,0), "orbit yaw");
        check(spin[8]<0&&spin[8]>-.1f,"yaw is gentle and faces eye");
        for(int i=0;i<40;i++) h.moveFacing(spin,.4f,0,0,.5f,0,.5f);
        eq(spin[12]-spin[8]*.27f,.4f);eq(spin[14]-spin[10]*.27f,-.27f);
        check(spin[8]<-.8f,"orbit follows grab-time eye, not current head");
        check(h.moveFacing(spin,.4f,.1f,0,.5f,0,.5f),"carry with existing yaw");
        eq(spin[12]-spin[8]*.27f,.4f);eq(spin[13]-spin[9]*.27f,.1f);
        System.out.println("HeldWindow diagonal, orbit, no-jump, clamping, relatch and finite checks passed");
    }
}
