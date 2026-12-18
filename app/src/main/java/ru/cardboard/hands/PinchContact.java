package ru.cardboard.hands;

/** Thumb/index midpoint and one-owner-per-closure arbitration, on the render thread. */
final class PinchContact {
    static final int NONE=0, MENU=1, OBJECT=2;
    private int owner;
    int owner(){return owner;}
    void reset(){owner=NONE;}
    int update(boolean down,boolean nearObject,boolean overMenu){
        if(!down)reset();
        else if(owner==NONE)owner=nearObject||!overMenu?OBJECT:MENU;
        return owner;
    }
    static void indexTip(float[] out,float[] hand) {
        System.arraycopy(hand,24,out,0,3);
    }
    static void midpoint(float[] out,float[] hand) {
        for(int axis=0;axis<3;axis++)out[axis]=(hand[12+axis]+hand[24+axis])*.5f;
    }
}
