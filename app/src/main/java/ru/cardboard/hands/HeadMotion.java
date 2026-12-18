package ru.cardboard.hands;

import java.util.Arrays;

/** Visual anchor plus short, bounded IMU prediction; no free inertial dead reckoning. */
final class HeadMotion {
    private static final long FRESH=550_000_000L;
    private static final float[] LOW={-1.25f,-.50f,-.85f},HIGH={1.25f,.60f,.95f};
    private final float[] anchor=new float[3], prediction=new float[3], velocity=new float[3], render=new float[3];
    private final float[] basis=new float[16];
    private long visual,imu,sampled;
    private boolean moving;

    synchronized void reset(float[] landscapeToWorld){
        System.arraycopy(landscapeToWorld,0,basis,0,16);
        Arrays.fill(anchor,0);Arrays.fill(prediction,0);Arrays.fill(velocity,0);Arrays.fill(render,0);
        visual=imu=sampled=0;moving=false;
    }
    synchronized void visual(float[] delta,int inliers,long at){
        if(at<=visual)return;
        float weight=Math.min(1f,.72f+.022f*inliers);
        for(int i=0;i<3;i++){
            anchor[i]+=delta[i]*weight;
            prediction[i]=0;
            if(Math.abs(delta[i])<.001f)velocity[i]*=.25f;
        }
        for(int i=0;i<3;i++){
            int col=i*4;
            float v=basis[col]*anchor[0]+basis[col+1]*anchor[1]+basis[col+2]*anchor[2];
            float excess=Math.max(LOW[i],Math.min(HIGH[i],v))-v;
            for(int j=0;j<3;j++)anchor[j]+=basis[col+j]*excess;
        }
        visual=at;
    }
    synchronized void acceleration(float x,float y,float z,long at){
        float dt=delta(at,imu,.035f);imu=at;
        moving=x*x+y*y+z*z>.24f*.24f;
        if(visual==0||at<visual||at-visual>FRESH)return;
        if(!moving)x=y=z=0f;
        float drag=(float)Math.exp(-8.5f*dt);
        push(0,x,dt,drag);push(1,y,dt,drag);push(2,z,dt,drag);
    }
    private void push(int i,float a,float dt,float drag){
        velocity[i]=Math.max(-.7f,Math.min(.7f,(velocity[i]+a*dt)*drag));
        prediction[i]=Math.max(-.045f,Math.min(.045f,prediction[i]+velocity[i]*dt));
    }
    synchronized void sample(float[] out,long at){
        float dt=delta(at,sampled,.05f);sampled=at;
        boolean fresh=visual!=0&&at-visual<=FRESH;
        float alpha=(float)-Math.expm1(-18f*dt);
        float decay=(float)Math.exp(-.20f*dt);
        boolean still=imu==0||at-imu>200_000_000L||!moving;
        for(int i=0;i<3;i++){
            if(!fresh){
                velocity[i]=0;prediction[i]=0;
                if(still)anchor[i]*=decay;
            }
            render[i]+=(anchor[i]+prediction[i]-render[i])*alpha;
            out[i]=render[i];
        }
    }
    static void clampRoom(float[] pose){
        for(int i=0;i<3;i++)pose[12+i]=Math.max(LOW[i],Math.min(HIGH[i],pose[12+i]));
    }
    private static float delta(long now,long previous,float max){
        if(previous==0||now<=previous)return 0f;
        return Math.min(max,(now-previous)*1e-9f);
    }
}
