package ru.cardboard.hands;

/** UI pinch hysteresis. Does not change the physics grab classifier. */
final class VrGesture {
    private boolean down, needsRelease;
    private long started,lastMatch;
    boolean isDown(){return down;}
    long started(){return started;}
    void reset(){down=false;started=lastMatch=0L;}
    void cancelUntilRelease(){reset();needsRelease=true;}
    boolean feedback(boolean fresh,boolean captured,boolean consumed) {
        return fresh && captured && !consumed && down && !needsRelease;
    }
    void update(float[] hand,boolean fresh,long now){
        if(!fresh||hand==null||hand.length!=63){if(lastMatch!=0L&&now-lastMatch>130_000_000L)cancelUntilRelease();return;}
        float scale=(length(hand,0,9)+length(hand,5,17))*.5f;
        if(!Float.isFinite(scale)||scale<.025f){if(down)cancelUntilRelease();return;}
        float gap=length(hand,4,8)/scale;
        if(!Float.isFinite(gap)){if(down)cancelUntilRelease();return;}
        if(gap>=.42f){needsRelease=false;reset();return;}
        if(needsRelease)return;
        if(gap<=(down?.36f:.29f)||OkPose.matches(hand,down)){
            if(!down)started=now;
            down=true;lastMatch=now;
        }else if(down&&now-lastMatch>115_000_000L)cancelUntilRelease();
    }
    private static float length(float[] h,int a,int b){
        a*=3;b*=3;float x=h[a]-h[b],y=h[a+1]-h[b+1],z=h[a+2]-h[b+2];
        return (float)Math.sqrt(x*x+y*y+z*z);
    }
}
