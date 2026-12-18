package ru.cardboard.hands;

public final class PhysicsTest {
    private static final float FRAME=1/60f;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        System.out.println("PASS "+message);
    }
    private static void point(float[] h,int k,float x,float y,float z,float a,float b,float c,float theta){
        float co=(float)Math.cos(theta),si=(float)Math.sin(theta);
        h[k*3]=x+a*co-b*si;h[k*3+1]=y+a*si+b*co;h[k*3+2]=z+c;
    }
    private static float[] hand(float x,float y,float z,float theta,boolean squeeze,boolean middle){
        float[] h=new float[63];
        for(int k=0;k<21;k++)point(h,k,x,y,z,0f,0f,0f,theta);
        point(h,0,x,y,z,0,-.13f,.01f,theta);
        point(h,5,x,y,z,.038f,-.051f,.01f,theta);
        point(h,9,x,y,z,0,-.047f,.01f,theta);
        point(h,17,x,y,z,-.037f,-.06f,.008f,theta);
        point(h,4,x,y,z,-.005f,0,0,theta);
        float pinch=squeeze?.005f:.051f;
        point(h,8,x,y,z,middle?.055f:pinch,0,0,theta);
        point(h,12,x,y,z,middle?pinch:.06f,0,0,theta);
        return h;
    }
    private static void run(SimplePhysicsEngine e,int count){for(int i=0;i<count;i++)e.step(FRAME,null);}

    public static void main(String[] args){
        SimplePhysicsEngine e=new SimplePhysicsEngine();
        check(e.cubes.length==12 && e.cubes[0].size!=e.cubes[1].size,"twelve differently sized bodies");
        SimplePhysicsEngine.Cube c=e.cubes[0];
        float sx=c.x,sy=c.y,sz=c.z;
        run(e,120);
        check(Math.abs(c.y-sy)<.001f,"table support at rest");
        boolean allSupported=true;
        for(SimplePhysicsEngine.Cube cube:e.cubes)allSupported&=Math.abs(cube.y-(SimplePhysicsEngine.TABLE_Y+cube.size*.5f))<.001f;
        check(allSupported,"all twelve spawned bodies fit on the new table");
        e.step(FRAME,hand(sx,sy,sz,0,true,false));
        check(e.heldIndex()==0,"thumb/index pinch acquires nearby cube");
        for(int i=1;i<=9;i++)e.step(FRAME,hand(sx+i*.007f,sy+i*.020f,sz,.10f*i,true,false));
        check(c.y>sy+.15f&&Math.abs(c.rotation[1])>.45f,"cube follows pinch translation and palm rotation");
        float dx=c.x,dy=c.y,rs=c.rotation[1];
        e.step(FRAME,hand(sx+.064f,sy+.18f,sz,.9f,false,false));
        check(e.heldIndex()==-1&&c.x>dx+.001f&&c.y>dy+.001f,"release preserves upward and horizontal inertia");
        check(Math.abs(c.rotation[1]-rs)>.01f,"release preserves angular inertia");
        e.reset();e.step(FRAME,hand(c.x,c.y,c.z,0,true,true));
        check(e.heldIndex()==0,"thumb/middle pinch acquires nearby cube");
        e.step(FRAME,hand(c.x,c.y+.20f,c.z,0,true,true));dx=c.x;dy=c.y;e.step(FRAME,null);
        check(e.heldIndex()==-1&&Math.abs(c.x-dx)<.001f&&c.y<dy,"tracking loss drops without throwing");
        run(e,100);
        check(Math.abs(c.y-(SimplePhysicsEngine.TABLE_Y+c.size*.5f))<.002f,"return to table after drop");

        e.reset();
        e.step(FRAME,hand(.94f,.1f,-.6f,0,true,false));
        check(e.heldIndex()==-1,"pinch outside the cube range cannot grab");
        e.step(FRAME,new float[63]);
        check(e.heldIndex()==-1,"degenerate palm cannot create invalid transforms");

        e.reset();SimplePhysicsEngine.Cube b=e.cubes[1];
        b.x=c.x+(c.size+b.size)*.32f;b.z=c.z;
        run(e,4);
        check(Math.abs(b.x-c.x)>(c.size+b.size)*.5f-.002f,"overlapping cubes separate");

        e.reset();c.x=.65f;
        run(e,200);
        check(Math.abs(c.y-(SimplePhysicsEngine.FLOOR_Y+c.size*.5f))<.002f,"cube beyond table lands on floor");
        boolean smaller=true;
        for(SimplePhysicsEngine.Cube cube:e.cubes)smaller&=cube.size<.07f;
        check(smaller,"all bodies fit below seven centimetres");
        e.reset();
        c.y+=.20f;
        float floating=c.y;
        e.toggleGravity();
        run(e,90);
        check(!e.gravityEnabled()&&Math.abs(c.y-floating)<.0005f,"gravity off: stationary airborne cube floats");
        e.toggleGravity();
        run(e,100);
        check(e.gravityEnabled()&&Math.abs(c.y-(SimplePhysicsEngine.TABLE_Y+c.size*.5f))<.002f,"gravity on: floating cube lands");
        e.reset();
        int spheres=0;
        for(SimplePhysicsEngine.Cube body:e.cubes) if(body.sphere)spheres++;
        check(spheres==4,"eight cubes and four spheres");
        SimplePhysicsEngine.Cube ball=e.cubes[8];
        e.step(FRAME,hand(ball.x,ball.y,ball.z,0,true,false));
        check(e.heldIndex()==8,"thumb/index pinch acquires a sphere");
        e.reset();
        ball.y+=.24f;
        float previous=ball.y;
        boolean sawBounce=false;
        for(int i=0;i<50;i++){
            e.step(FRAME,null);
            if(ball.y>previous+.008f) sawBounce=true;
            previous=ball.y;
        }
        check(sawBounce,"falling sphere rebounds from the tabletop");
        LabButtons buttons = new LabButtons();
        float[] finger = new float[63];
        finger[24] = LabButtons.x(LabButtons.RESET);
        finger[26] = LabButtons.z(LabButtons.RESET);
        final float deck=SimplePhysicsEngine.TABLE_Y;
        finger[25]=deck+.023f;
        check(buttons.update(finger)==-1,"entry under cap cannot activate switch");
        finger[25]=deck+.050f;
        check(buttons.update(finger)==-1&&buttons.reservesGrab(),"above cap arms and reserves contact without firing");
        float capBefore=buttons.centerY(LabButtons.RESET);
        finger[25]=deck+.033f;
        check(buttons.update(finger)==-1&&buttons.centerY(LabButtons.RESET)<capBefore,"shallow contact moves the cap without firing");
        finger[25]=deck+.024f;
        check(buttons.update(finger)==LabButtons.RESET&&buttons.update(finger)==-1,"deep contact fires Reset once per push");
        finger[25]=deck+.040f;
        check(buttons.update(finger)==-1,"shallow release does not rearm");
        finger[25]=deck+.024f;
        check(buttons.update(finger)==-1,"jitter below release threshold cannot fire again");
        finger[25]=deck+.054f;
        buttons.update(finger);
        finger[25]=deck+.024f;
        check(buttons.update(finger)==LabButtons.RESET,"full release permits next push");
        buttons.update(null);
        finger[24]=LabButtons.x(LabButtons.GRAVITY);
        finger[26]=LabButtons.z(LabButtons.GRAVITY);
        check(buttons.update(finger)==-1,"tracking reacquisition below the cap does not fire");
        finger[25]=deck+.054f;
        buttons.update(finger);
        finger[25]=deck+.024f;
        check(buttons.update(finger)==LabButtons.GRAVITY,"second position maps to Gravity");
        e.reset();
        sx=c.x;sy=c.y;sz=c.z;
        e.stepHandPinch(FRAME,hand(sx,sy+.065f,sz,0,true,false),true);
        check(e.heldIndex()==-1,"external pinch rejects gap beyond 2.6 cm from cube surface");
        e.stepHandPinch(FRAME,hand(sx,sy,sz,0,true,false),true);
        check(e.heldIndex()==-1,"closed fingers entering surface cannot acquire without a new edge");
        e.stepHandPinch(FRAME,hand(sx,sy,sz,0,false,true),false);
        check(e.heldIndex()==-1,"middle finger alone cannot acquire in production path");
        float[] contactHand=hand(sx,sy+c.size*.5f+.020f,sz,0,true,false);
        check(e.handPinchTarget(contactHand)==0,"feedback target matches midpoint on an actual face");
        e.stepHandPinch(FRAME,contactHand,true);
        check(e.heldIndex()==0,"external thumb/index edge acquires near surface");
        for(int i=1;i<=5;i++)e.stepHandPinch(FRAME,hand(sx,sy+c.size*.5f+.020f+i*.015f,sz,0,true,false),true);
        float lifted=c.y;
        e.stepHandPinch(FRAME,contactHand,false);
        check(e.heldIndex()==-1&&c.y>lifted,"external release preserves throw from tracking velocity");
        e.reset();
        e.stepHandPinch(FRAME,contactHand,true);
        e.stepHandPinch(FRAME,hand(sx,sy+.18f,sz,0,true,false),true);
        lifted=c.y;
        e.stepHandPinch(FRAME,null,false);
        check(e.heldIndex()==-1&&c.y<lifted,"external tracking loss releases without throwing");
        e.stepHandPinch(FRAME,hand(c.x,c.y,c.z,0,true,false),true);
        check(e.heldIndex()==-1,"closed reacquisition after tracking loss does not grab");
        e.reset();
        ball=e.cubes[8];
        float corner=(ball.size*.5f+.023f)*.8f;
        check(e.handContactTarget(ball.x+corner,ball.y+corner,ball.z+corner)==-1,
            "sphere candidate rejects excess radial distance in bounding-box corner");
        System.out.println("Physics tests passed.");
    }
}
