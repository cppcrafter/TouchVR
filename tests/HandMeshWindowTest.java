package ru.cardboard.hands;

import java.nio.FloatBuffer;

public final class HandMeshWindowTest {
    static int count;
    static void ok(boolean passed,String text){if(!passed)throw new AssertionError(text);count++;}
    static boolean near(float a,float b){return Math.abs(a-b)<.0001f;}
    public static void main(String[] args) {
        VrWindowPose w=new VrWindowPose();
        w.move(0f,0f,-.42f,1f);
        ok(near(w.z,-.28f),"grab must not jump");
        w.move(.03f,.02f,-.36f,1f);
        ok(near(w.z,-.22f)&&near(w.x,.03f)&&near(w.y,.02f),"move on X/Y/Z");
        ok(near(w.u(w.x,1f),.5f)&&near(w.v(w.y,1f),.5f),"render is aligned with hit region");
        w.move(.03f,.02f,1f,1f);
        ok(near(w.z,-.20f),"near-plane limit");
        w.move(.03f,.02f,-2f,1f);
        ok(near(w.z,-.78f),"far limit");
        w.move(Float.NaN,0f,0f,1f);
        ok(near(w.z,-.78f),"reject invalid tracking");
        w.release();w.move(-.03f,.08f,-.49f,1f);
        ok(near(w.z,-.78f),"reacquire without snap");
        float[] h=new float[63];
        h[2]=-.48f;
        for(int f=0;f<5;f++)for(int j=0;j<4;j++){
            int i=(1+f*4+j)*3;
            h[i]=.023f*(f-2);h[i+1]=.043f+j*.023f;h[i+2]=-.48f-j*.004f;
        }
        float palm=HandMesh.palm(h,0);
        h[24]+=.11f;
        ok(near(palm,HandMesh.palm(h,0)),"tip motion does not move the palm pointer");
        FloatBuffer fb=FloatBuffer.allocate(HandMesh.MAX_VERTICES*6);
        HandMesh mesh=new HandMesh();int vertices=mesh.fill(fb,h);
        ok(vertices==HandMesh.MAX_VERTICES&&vertices*6==fb.remaining(),"complete palm and fifteen finger segments");
        boolean depth=false, finite=true, normals=true;
        while(fb.remaining()>=6){
            float x=fb.get(),y=fb.get(),z=fb.get(),nx=fb.get(),ny=fb.get(),nz=fb.get();
            depth|=Math.abs(z+.48f)>.008f;
            finite&=Float.isFinite(x+y+z+nx+ny+nz);
            normals&=Math.abs(nx*nx+ny*ny+nz*nz-1f)<.001f;
        }
        ok(depth&&finite&&normals,"solid volume with normalized surface normals");
        ok(mesh.fill(fb,new float[63])==0,"reject degenerate hand");
        System.out.println(count+" mesh/window assertions passed");
    }
}
