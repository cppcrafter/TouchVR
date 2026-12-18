package ru.cardboard.hands;

/** Extra release hysteresis for an acquired object, not for clicking menus. */
final class ObjectPinch {
    private long ambiguousSince=Long.MIN_VALUE;
    void reset(){ambiguousSince=Long.MIN_VALUE;}
    boolean keep(float[] hand,boolean menuPinch,long now){
        if(hand==null||hand.length!=63){reset();return false;}
        float scale=(distance(hand,0,9)+distance(hand,5,17))*.5f;
        float gap=distance(hand,4,8)/scale;
        if(!Float.isFinite(gap)||scale<.025f||gap>=.56f){reset();return false;}
        if(menuPinch||gap<=.36f){reset();return true;}
        if(ambiguousSince==Long.MIN_VALUE)ambiguousSince=now;
        return now-ambiguousSince<=105_000_000L;
    }
    static boolean bypassUi(boolean modelHeld,boolean hammerHeld){return modelHeld||hammerHeld;}
    private static float distance(float[] h,int i,int j){
        int a=i*3,b=j*3;
        float x=h[a]-h[b],y=h[a+1]-h[b+1],z=h[a+2]-h[b+2];
        return (float)Math.sqrt(x*x+y*y+z*z);
    }
}
