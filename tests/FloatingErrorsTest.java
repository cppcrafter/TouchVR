package ru.cardboard.hands;

public final class FloatingErrorsTest {
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
    private static boolean near(float a,float b){return Math.abs(a-b)<.00001f;}
    private static float[] palm(float angle){
        float[] joints=new float[63];
        float c=(float)Math.cos(angle), s=(float)Math.sin(angle);
        joints[15]=.04f*c;joints[16]=.04f*s;
        joints[51]=-.04f*c;joints[52]=-.04f*s;
        joints[27]=-.08f*s;joints[28]=.08f*c;
        return joints;
    }
    public static void main(String[] args){
        FloatingErrors f=new FloatingErrors();
        for(int i=0;i<FloatingErrors.COUNT;i++)check(f.spawn(0,0,0)==i,"spawn free slot "+i);
        check(f.spawn(0,0,0)==-1,"cap of five words");
        boolean separate=true;
        for(int i=0;i<5;i++)for(int j=i+1;j<5;j++)if(Math.abs(f.x(i)-f.x(j))<FloatingErrors.WIDTH
            &&Math.abs(f.y(i)-f.y(j))<FloatingErrors.HEIGHT&&Math.abs(f.z(i)-f.z(j))<FloatingErrors.DEPTH)separate=false;
        check(separate,"spawned words have distinct physical bounds");
        float x=f.x(0),y=f.y(0),z=f.z(0);
        check(f.touchTarget(x,y,z)==0&&f.touchTarget(x,y,z+.08f)==-1,"touch is shape and depth aware");
        check(!f.updateTouch(x,y,z,true,false),"already held gesture does not acquire");
        check(f.updateTouch(x+.030f,y,z,true,true)&&f.heldIndex()==0,"pinch grabs without snapping");
        check(f.updateTouch(x+.13f,y,z,true,false)&&near(f.x(0),x+.10f),"exact drag maintains grip offset");
        float held=f.x(0);
        f.updateTouch(0,0,0,false,false);
        check(near(f.x(0),held)&&f.heldIndex()==-1,"release freezes word");
        f.clear();
        int i=f.spawn(1,.2f,2,1,0,0);
        check(i==0&&f.x(0)>1.45f,"spawn uses head forward when provided");
        x=f.x(0);y=f.y(0);z=f.z(0);
        check(f.rayTarget(x,y,z,1,.2f,2)==0&&f.rayTarget(x,y+.5f,z,1,.2f,2)==-1,"gamepad ray tests near hit and miss");
        check(f.updateRay(x,y,z,1,.2f,2,true,true),"ray edge acquires");
        f.updateRay(x+.13f,y+.05f,z,1,.2f,2,true,false);
        check(near(f.x(0),x+.13f)&&near(f.y(0),y+.05f),"ray moves held word");
        f.updateRay(Float.NaN,0,0,1,.2f,2,true,false);
        check(f.heldIndex()==-1&&near(f.x(0),x+.13f),"invalid tracking freezes exact last value");
        f.clear();
        check(f.touchTarget(x,y,z)==-1,"clear removes pickable words");
        f.spawn(0,0,0);
        x=f.x(0);y=f.y(0);z=f.z(0);
        f.updateTouch(x+.02f,y,z,true,true,palm(0));
        check(near(f.rotation(0)[0],1f)&&near(f.x(0),x),"initial palm frame does not snap orientation or position");
        f.updateTouch(x+.02f,y,z,true,false,palm((float)Math.PI*.5f));
        check(near(f.rotation(0)[1],1f)&&near(f.x(0),x+.02f)&&near(f.y(0),y-.02f),
            "90-degree wrist turn rotates model and grips about the pinch pivot");
        f.release();
        x=f.x(0);y=f.y(0);
        check(f.touchTarget(x,y+.060f,z)==0&&f.touchTarget(x+.060f,y,z)==-1,"rotated shape bounds govern touch");
        check(f.rayTarget(x,y+.060f,z,x,y+.060f,0)==0&&f.rayTarget(x+.060f,y,z,x+.060f,y,0)==-1,
            "ray uses rotated shape bounds");
        f.updateTouch(x,y,z,true,true,palm(.25f));
        check(near(f.rotation(0)[1],1f),"regrab at different palm angle keeps an existing rotation");
        f.updateTouch(x,y,z,true,false,new float[63]);
        check(near(f.rotation(0)[1],1f),"degenerate hand basis freezes orientation");
        f.updateTouch(x,y,z,true,false,palm(.5f));
        check(near(f.rotation(0)[1],1f),"basis recovers without rotating model on first frame");
        f.updateTouch(Float.NaN,y,z,true,false,palm(0));
        check(f.heldIndex()==-1&&near(f.rotation(0)[1],1f),"loss preserves last orientation as well as last position");
        f.updateRay(x,y,z,x,y,0,true,true);
        f.updateRay(x+.1f,y,z,x,y,0,true,false);
        check(near(f.rotation(0)[1],1f),"ray-only movement keeps orientation without wrist data");
    }
}
