package ru.cardboard.hands;

public final class RangePhysicsTest {
    private static final float DT=1f/60f;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
    private static int down(SimplePhysicsEngine e){int n=0;for(int i=0;i<e.cubes.length;i++)if(e.isRangeTargetDown(i))n++;return n;}
    private static float[] hand(float x,float y,float z){
        float[] h=new float[63];
        for(int i=0;i<21;i++){h[3*i]=x;h[3*i+1]=y;h[3*i+2]=z;}
        h[1]-=.13f;
        h[15]+=.038f;h[16]-=.051f;
        h[28]-=.047f;
        h[51]-=.037f;h[52]-=.060f;
        h[12]-=.005f;h[24]+=.005f;
        return h;
    }
    public static void main(String[] args){
        SimplePhysicsEngine e=new SimplePhysicsEngine();
        for(int round=1;round<=3;round++){
            e.resetRange(round);
            int targets=0,active=0;
            for(int i=0;i<e.cubes.length;i++){if(e.isRangeTarget(i))targets++;if(e.isBodyActive(i))active++;}
            check(targets==2*round+2&&active==targets+1,"distinct tower layout round "+round);
            for(int i=0;i<180;i++)e.step(DT,null);
            check(down(e)==0&&!e.shouldRespawnRangeBall(),"settling alone cannot score/respawn round "+round);
        }
        e.resetRange(1);
        SimplePhysicsEngine.Cube ball=e.cubes[8], aim=e.cubes[0], top=e.cubes[1];
        check(e.handContactTarget(aim.x,aim.y,aim.z)==-1&&e.markerTarget(aim.x,aim.y,aim.z,0,0,0)==-1,"target cubes not grabbable by either input");
        top.x+=.10f;
        for(int i=0;i<30;i++)e.step(DT,null);
        check(down(e)==0,"manual displacement alone cannot score");
        e.resetRange(1);
        check(e.handContactTarget(ball.x,ball.y,ball.z)==8,"range ball is the contact target");
        e.stepMarker(DT,ball.x,ball.y,ball.z,0,0,0,true,true);
        check(e.heldIndex()==8,"marker acquires ball");
        float x=ball.x,y=ball.y,z=ball.z;
        e.stepMarker(DT,aim.x,y,z,0,0,0,true,false);
        x=aim.x;
        for(int i=1;i<=5;i++)e.stepMarker(DT,x,y,z-i*.019f,0,0,0,true,false);
        check(!e.shouldRespawnRangeBall(),"held ball cannot respawn");
        e.stepMarker(DT,x,y,z-.095f,0,0,0,false,false);
        for(int i=0;i<80;i++)e.step(DT,null);
        check(down(e)>0,"released ball knocks target down with simulated collision");
        int score=down(e);
        for(int i=0;i<120;i++)e.step(DT,null);
        check(down(e)>=score&&e.shouldRespawnRangeBall(),"score latches and spent ball can respawn");
        e.respawnRangeBall();
        check(!e.shouldRespawnRangeBall()&&down(e)>=score,"respawn restores ball without losing progress");
        e.resetRange(1);
        y=ball.y;z=ball.z;
        e.stepHandPinch(DT,hand(ball.x,y,z),false);
        e.stepHandPinch(DT,hand(ball.x,y,z),true);
        check(e.heldIndex()==8,"thumb/index pinch acquires range ball");
        e.stepHandPinch(DT,hand(aim.x,y,z),true);
        for(int i=1;i<=5;i++)e.stepHandPinch(DT,hand(aim.x,y,z-i*.019f),true);
        e.stepHandPinch(DT,hand(aim.x,y,z-.095f),false);
        for(int i=0;i<80;i++)e.step(DT,null);
        check(down(e)>0,"thumb/index release scores from actual simulated ball collision");
        e.reset();
        check(e.isBodyActive(11)&&!e.isRangeBall(8),"sandbox reset keeps all objects active");
    }
}
