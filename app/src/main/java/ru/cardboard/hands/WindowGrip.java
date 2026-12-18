package ru.cardboard.hands;
/** Top bars in panel-local metres before the common scale. Browser supplies its own title hit strip. */
final class WindowGrip {
    static final int DRAG=64;
    static final float H=.016f;
    private static final float[] Y={.019f,.174f,0f,.153f,.087f,.143f,.171f};
    private static final float[] WIDTH={.114f,.092f,0f,.101f,.094f,.103f,.112f};
    static float y(int mode){return Y[mode];}
    static float halfWidth(int mode){return WIDTH[mode];}
    static boolean hit(int mode,float x,float y){
        return mode!=2&&Math.abs(x)<=halfWidth(mode)&&Math.abs(y-y(mode))<=H*.5f;
    }
}
