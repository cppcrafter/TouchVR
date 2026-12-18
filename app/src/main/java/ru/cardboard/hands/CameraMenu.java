package ru.cardboard.hands;
final class CameraMenu {
    static final int BACK=0, PLACE=1, VIEW=2, COUNT=3;
    static final float H=.042f;
    static float x(int i){return (i-1)*.111f;}
    static float y(int i){return .004f;}
    static float width(int i){return .101f;}
    static int target(float x,float y){
        for(int i=0;i<COUNT;i++)if(Math.abs(x-x(i))<=width(i)*.5f&&Math.abs(y-y(i))<=H*.5f)return i;
        return -1;
    }
}
