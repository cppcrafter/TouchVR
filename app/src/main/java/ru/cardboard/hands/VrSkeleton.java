package ru.cardboard.hands;

import java.nio.FloatBuffer;

final class VrSkeleton {
    static final int[] BONES={0,1,1,2,2,3,3,4,0,5,5,6,6,7,7,8,5,9,9,10,10,11,11,12,
            9,13,13,14,14,15,15,16,13,17,17,18,18,19,19,20,17,0};
    static final int VERTICES=BONES.length+21;
    static void fill(FloatBuffer dst,float[] h){
        dst.clear();
        for(int j:BONES) v(dst,h,j);
        for(int j=0;j<21;j++)v(dst,h,j);
        dst.flip();
    }
    private static void v(FloatBuffer b,float[] h,int j){int i=j*3;b.put(h,i,3).put(0).put(0).put(1);}
}
