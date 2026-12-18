package ru.cardboard.hands;

import java.util.Arrays;

/** Bounded One Euro detector filter followed by render-clock interpolation. GL-thread only. */
public final class OneEuroHand {
    private static final int N=63, HISTORY=4;
    private static final long STALE_NS=250_000_000L;
    private static final double TAU=2.0*Math.PI;
    private static final float MAX_SPEED=4f, MAX_PREDICT=.045f;
    private final float[] raw=new float[N], filtered=new float[N], velocity=new float[N];
    private final float[] display=new float[N];
    private final float[][] history=new float[HISTORY][N];
    private final long[] times=new long[HISTORY];
    private long stamp,lastDisplay,period=62_000_000L,candidateAt=Long.MIN_VALUE;
    private int count, latest;
    private float candidateX,candidateY,candidateZ;
    private boolean valid,displayed;

    public void reset() {
        valid=false;displayed=false;count=0;candidateAt=Long.MIN_VALUE;period=62_000_000L;
    }

    public boolean update(float[] xyz,long nanos,TrackingTuning tuning) {
        if(xyz==null||xyz.length!=N)return false;
        for(float v:xyz)if(!Float.isFinite(v))return false;
        if(valid&&nanos<=stamp)return false;
        if(!valid||nanos-stamp>STALE_NS){
            System.arraycopy(xyz,0,raw,0,N);
            System.arraycopy(xyz,0,filtered,0,N);
            Arrays.fill(velocity,0);
            if(!valid||nanos-stamp>500_000_000L)displayed=false;
            valid=true;stamp=nanos;count=0;latest=HISTORY-1;candidateAt=Long.MIN_VALUE;
            push(nanos);
            return true;
        }
        final long gap=nanos-stamp;
        final float dt=Math.max(.001f,gap*1e-9f);
        float x=palm(xyz,0),y=palm(xyz,1),z=palm(xyz,2);
        float shiftX=x-palm(raw,0),shiftY=y-palm(raw,1),shiftZ=z-palm(raw,2);
        final float jump=Math.max(.18f,2.9f*dt);
        if(length2(shiftX,shiftY,shiftZ)>jump*jump){
            if(candidateAt==Long.MIN_VALUE||nanos-candidateAt>160_000_000L
                    ||length2(x-candidateX,y-candidateY,z-candidateZ)>.13f*.13f){
                candidateAt=nanos;candidateX=x;candidateY=y;candidateZ=z;
                return false; // One implausible estimate must not move the whole hand.
            }
        }
        candidateAt=Long.MIN_VALUE;
        long onePeriod=Math.max(32_000_000L,Math.min(80_000_000L,gap));
        period=(period*3+onePeriod)/4;
        float da=alpha(tuning.derivativeCutoff,dt);
        for(int i=0;i<N;i+=3){
            // A single bad joint must not stretch the finger far outside the palm motion.
            float dx=xyz[i]-raw[i]-shiftX,dy=xyz[i+1]-raw[i+1]-shiftY,dz=xyz[i+2]-raw[i+2]-shiftZ;
            float d2=length2(dx,dy,dz);
            float guard=Math.min(.17f,.085f+.65f*dt);
            float scale=d2>guard*guard?guard/(float)Math.sqrt(d2):1f;
            step(i,raw[i]+shiftX+dx*scale,dt,da,tuning);
            step(i+1,raw[i+1]+shiftY+dy*scale,dt,da,tuning);
            step(i+2,raw[i+2]+shiftZ+dz*scale,dt,da,tuning);
        }
        stamp=nanos;push(nanos);
        return true;
    }

    private void step(int i,float value,float dt,float derivativeAlpha,TrackingTuning t){
        float v=clip((value-raw[i])/dt,MAX_SPEED);
        velocity[i]+=derivativeAlpha*(v-velocity[i]);
        float cutoff=t.minCutoff+t.beta*Math.abs(velocity[i]);
        filtered[i]+=alpha(cutoff,dt)*(value-filtered[i]);
        raw[i]=value;
    }

    private void push(long nanos){
        latest=(latest+1)%HISTORY;
        times[latest]=nanos;
        System.arraycopy(filtered,0,history[latest],0,N);
        count=Math.min(HISTORY,count+1);
    }

    public boolean sample(float[] out,long nanos,TrackingTuning tuning){
        if(!valid||out==null||out.length<N||nanos-stamp>STALE_NS)return false;
        // Smooth/off keeps a full sample behind; responsive mode trades some of
        // that delay for bounded forward motion. Prediction stops advancing when
        // the next camera sample is overdue, so brief loss does not cause drift.
        long delay=Math.max(24_000_000L,Math.min(85_000_000L,period+3_000_000L));
        long advance=Math.min(tuning.predictionMs*1_000_000L,delay-9_000_000L);
        long target=nanos-delay+advance;
        int lo=(latest-count+1+HISTORY)%HISTORY,hi=lo;
        for(int n=1;n<count;n++){
            if(target<=times[hi])break;
            lo=hi;hi=(hi+1)%HISTORY;
        }
        if(target>times[hi])lo=hi;
        float blend=lo==hi?0:Math.max(0f,Math.min(1f,(float)(target-times[lo])/(times[hi]-times[lo])));
        long extrapolationCap=Math.min(tuning.predictionMs*1_000_000L,Math.min(period/2,29_000_000L));
        float extra=Math.max(0L,Math.min(extrapolationCap,target-stamp))*1e-9f;
        final float[] a=history[lo], b=history[hi];
        float dt=displayed?Math.max(0f,Math.min(.050f,(nanos-lastDisplay)*1e-9f)):0f;
        float response=displayed?(float)(1.0-Math.exp(-dt/(advance>0?.011f:.020f))):1f;
        float maxStep=3.0f*dt;
        for(int i=0;i<N;i+=3){
            float px=velocity[i]*extra,py=velocity[i+1]*extra,pz=velocity[i+2]*extra;
            float p2=length2(px,py,pz);
            if(p2>MAX_PREDICT*MAX_PREDICT){float k=MAX_PREDICT/(float)Math.sqrt(p2);px*=k;py*=k;pz*=k;}
            float x=a[i]+blend*(b[i]-a[i])+px,y=a[i+1]+blend*(b[i+1]-a[i+1])+py,z=a[i+2]+blend*(b[i+2]-a[i+2])+pz;
            if(displayed){
                float dx=(x-display[i])*response,dy=(y-display[i+1])*response,dz=(z-display[i+2])*response;
                float d2=length2(dx,dy,dz);
                float k=d2>maxStep*maxStep?maxStep/(float)Math.sqrt(d2):1f;
                x=display[i]+dx*k;y=display[i+1]+dy*k;z=display[i+2]+dz*k;
            }
            out[i]=display[i]=x;out[i+1]=display[i+1]=y;out[i+2]=display[i+2]=z;
        }
        displayed=true;lastDisplay=Math.max(nanos,lastDisplay);
        return true;
    }

    private static float palm(float[] h,int c){return (h[c]+h[15+c]+h[27+c]+h[39+c]+h[51+c])*.2f;}
    private static float length2(float a,float b,float c){return a*a+b*b+c*c;}
    private static float alpha(float hz,float dt){double x=TAU*hz*dt;return (float)(x/(1+x));}
    private static float clip(float v,float lim){return Math.max(-lim,Math.min(lim,v));}
}
