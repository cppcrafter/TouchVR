package ru.cardboard.hands;

import java.util.Arrays;

/** Camera-local position correction, applied before temporal filtering and head pose. */
final class HandAlignment {
    static final int P = 21 * 3;
    private static final int[] PALM = {0, 5, 9, 13, 17};
    private HandAlignment() {}

    static float bounded(float v,float max) {
        return Float.isFinite(v) ? Math.max(-max,Math.min(max,v)) : 0;
    }
    static float[] apply(float[] frame,float x,float y) {
        if (frame==null || frame.length!=P) return null;
        if (x==0 && y==0) return frame;
        float[] aligned=frame.clone();
        for(int i=0;i<P;i+=3) {aligned[i]+=x;aligned[i+1]+=y;}
        return aligned;
    }
    static float palm(float[] frame,int axis) {
        float sum=0;
        for(int i:PALM)sum+=frame[i*3+axis];
        return sum/PALM.length;
    }
    static final class Calibration {
        private final float[] x=new float[32], y=new float[32];
        private long first=-1;
        private int frames;
        private boolean fired;
        /** Returns corrective translation once. Camera thread only; null is not ready. */
        float[] add(float[] frame,long now) {
            if(fired||frame==null||frame.length!=P)return null;
            float px=palm(frame,0), py=palm(frame,1), pz=palm(frame,2);
            if(!Float.isFinite(px)||!Float.isFinite(py)||!Float.isFinite(pz)||pz>-.20f||pz< -1.0f)return null;
            if(first==-1)first=now;
            // Two seconds for the wearer to aim, then a robust, stationary sample.
            if(now-first<2_000_000_000L)return null;
            if(now-first>4_500_000_000L && frames<5){first=now;frames=0;return null;}
            if(frames<x.length){x[frames]=px;y[frames]=py;frames++;}
            if(now-first<2_650_000_000L||frames<5)return null;
            Arrays.sort(x,0,frames);Arrays.sort(y,0,frames);
            int lo=frames/5, hi=frames-1-lo;
            if(x[hi]-x[lo]>.12f||y[hi]-y[lo]>.12f){first=now;frames=0;return null;}
            fired=true;
            return new float[]{bounded(-x[frames/2],.32f),bounded(-y[frames/2],.25f)};
        }
    }
}
