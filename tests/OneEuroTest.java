package ru.cardboard.hands;

public final class OneEuroTest {
    private static int count;
    private static void check(boolean cond,String what){if(!cond)throw new AssertionError(what);count++;}
    private static TrackingTuning options(float beta,int prediction){return new TrackingTuning(1.8f,beta,1f,prediction,.10f,300);}
    private static float[] hand(float x){float[] out=new float[63];for(int i=0;i<63;i+=3){out[i]=x;out[i+2]=-.45f;}return out;}
    public static void main(String[] args){
        TrackingTuning quiet=options(5,0),fast=options(5,60),rigid=options(0,0);
        OneEuroHand f=new OneEuroHand();float[] out=new float[63], cmp=new float[63];
        check(!f.sample(out,0,quiet),"uninitialized");
        f.update(hand(0),0,quiet);
        check(f.sample(out,0,quiet)&&out[0]==0,"first pose");
        float peak=0;
        for(int i=1;i<=100;i++){ long t=i*16_666_667L;if(i%4==0)f.update(hand(i%8==0?.003f:-.003f),t,quiet);f.sample(out,t,quiet);peak=Math.max(peak,Math.abs(out[0]));}
        check(peak<.002f,"stationary jitter decreases");
        check(!f.update(hand(.01f),1,quiet),"old timestamp rejected");

        f=new OneEuroHand();OneEuroHand predicted=new OneEuroHand(), vanilla=new OneEuroHand();
        long t=0;float prev=0,max=0;int movingFrames=0;float lead=0, adaptiveLead=0;
        for(int i=0;i<=72;i++){
            t=i*16_666_667L;
            if(i%4==0){float[] h=hand(i*.005f);f.update(h,t,quiet);predicted.update(h,t,fast);vanilla.update(h,t,rigid);}
            f.sample(out,t,quiet);predicted.sample(cmp,t,fast);lead=Math.max(lead,cmp[0]-out[0]);
            vanilla.sample(cmp,t,rigid);adaptiveLead=Math.max(adaptiveLead,out[0]-cmp[0]);
            float diff=Math.abs(out[0]-prev);max=Math.max(max,diff);if(i>14&&diff>.0003f)movingFrames++;prev=out[0];
        }
        check(max<.013f,"no detector-period jumps at 15/60 Hz");
        check(movingFrames>50,"moves between detector samples");
        check(lead>.002f&&lead<.07f,"configurable bounded prediction lead");
        check(adaptiveLead>.005f,"adaptive cutoff responds faster");
        check(!f.update(hand(1.4f),t+50_000_000L,quiet),"single large whole-hand jump rejected");
        check(!f.update(null,t+66_000_000L,quiet)&&f.sample(out,t+76_000_000L,quiet),"short loss remains visible");
        prev=out[0];f.update(hand(.40f),t+110_000_000L,quiet);f.sample(out,t+116_000_000L,quiet);
        check(Math.abs(out[0]-prev)<.04f,"reacquired motion bounded");
        check(!f.sample(out,t+380_000_000L,quiet),"long loss hides hand");
        f.reset();check(!f.sample(out,t+381_000_000L,quiet),"explicit reset");
        float[] invalid=hand(0);invalid[0]=Float.NaN;check(!f.update(invalid,t+400_000_000L,quiet),"nonfinite rejected");
        System.out.println("One Euro/interpolation: "+count+" passed");
    }
}
