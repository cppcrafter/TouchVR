package ru.cardboard.hands;

public final class WindowDragControlTest {
    private static final long MS=1_000_000L;
    private static final float Z=-.27f;
    private static float[] pose(){float[] m=new float[16];m[0]=m[5]=m[10]=m[15]=1;return m;}
    private static void check(boolean yes,String name){if(!yes)throw new AssertionError(name);System.out.println("PASS "+name);}
    private static boolean offer(WindowDragControl w,long at,int src,boolean down,boolean edge,
                                 boolean hit,boolean empty,float[] p){
        return w.offer(at*MS,src,true,down,edge,hit,empty,p,0f,.08f,Z,0f,0f,Z);
    }
    private static boolean update(WindowDragControl w,long at,int src,boolean valid,boolean down,float x,float[] p){
        return w.updateHeld(at*MS,src,valid,down,p,x,.08f,Z,0,0,0);
    }
    private static float center(float[] p){return p[12]+p[8]*Z;}
    private static void aim(WindowDragControl w,float[] p,long at){
        offer(w,at,WindowDragControl.HAND,false,false,true,false,p);
        offer(w,at+30,WindowDragControl.HAND,false,false,true,false,p);
    }

    public static void main(String[] args){
        WindowDragControl w=new WindowDragControl();float[] p=pose();
        check(!offer(w,10,WindowDragControl.HAND,true,true,true,false,p),"single accidental pinch over grip cannot acquire");
        aim(w,p,100);
        check(!offer(w,150,WindowDragControl.HAND,true,true,false,false,p),"other button takes precedence over stale grip aim");
        aim(w,p,200);
        check(offer(w,270,WindowDragControl.HAND,true,true,false,true,p),"deliberate prior hand aim survives fingertip ray shift");
        check(update(w,287,WindowDragControl.HAND,true,true,.08f,p)&&center(p)>0,
            "capture consumes frames across arbitrary menu targets");
        float x=center(p);
        check(update(w,331,WindowDragControl.NONE,false,false,0,p)&&w.isHeld()&&center(p)==x,
            "brief dropout freezes exact pose and retains capture");
        check(update(w,352,WindowDragControl.HAND,true,true,.36f,p)&&center(p)==x,
            "reacquired hand is rebased without a window jump");
        update(w,369,WindowDragControl.HAND,true,true,.41f,p);
        check(center(p)>x,"movement resumes after rebase");
        check(update(w,385,WindowDragControl.HAND,true,false,.41f,p)&&!w.isHeld(),
            "valid open releases and consumes the release frame");
        check(offer(w,410,WindowDragControl.PAD,true,true,true,false,p),"pad/marker edge on actual grip immediately acquires");
        check(update(w,429,WindowDragControl.HAND,true,true,.41f,p)&&!w.isHeld(),
            "switching input source cannot transfer capture");
        check(!offer(w,442,WindowDragControl.PAD,true,true,true,false,p),"held pad after source loss does not regrab");
        offer(w,449,WindowDragControl.PAD,false,false,true,false,p);
        check(offer(w,463,WindowDragControl.PAD,true,true,true,false,p),"opening re-arms pad capture");
        update(w,620,WindowDragControl.NONE,false,false,0,p);
        check(!w.isHeld(),"long dropout ends capture");
        check(!offer(w,628,WindowDragControl.PAD,true,true,true,false,p),"still held after dropout stays blocked");
        for(int v=0;v<2;v++){
            w.reset();p=pose();
            offer(w,700,WindowDragControl.PAD,false,false,true,false,p);
            offer(w,720,WindowDragControl.PAD,true,true,true,false,p);
            long interval=v==0?8:17;
            for(long t=interval;t<=272;t+=interval)update(w,720+t,WindowDragControl.PAD,true,true,.20f,p);
            check(Math.abs(center(p)-.2)<.004,"stable translation at simulated "+(1000/interval)+" fps");
        }
    }
}
