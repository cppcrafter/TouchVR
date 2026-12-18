package ru.cardboard.hands;
/** Dock draw and hit-box geometry use the same local metres. */
final class LibraryLayout {
    static final int LAB=0,BROWSER=1,DRAW=2,EXIT=3,RECORD=4,CAMERA=5,ENVIRONMENTS=6,MODELS=7,COUNT=8;
    static final float WIDTH=.378f, HEIGHT=.137f, CENTER_Y=-.082f;
    private static final float[] X={-.145f,-.087f,-.029f,.065f,-.065f,.145f,.029f,.087f};
    static boolean isTile(int i){return i>=0&&i<COUNT&&i!=EXIT&&i!=RECORD;}
    static float x(int i){return X[i];}
    static int icon(int i){
        switch(i){
            case LAB: return 8;
            case BROWSER: return 9;
            case DRAW: return 10;
            case CAMERA: return 25;
            case ENVIRONMENTS: return 35;
            case MODELS: return 36;
            default: return -1;
        }
    }
    static int label(int i){
        switch(i){
            case LAB: return 1;
            case BROWSER: return 7;
            case DRAW: return 3;
            case CAMERA: return 17;
            case ENVIRONMENTS: return 27;
            case MODELS: return 28;
            default: return -1;
        }
    }
    static float y(int i){return isTile(i)?-.058f:-.116f;}
    static float width(int i){return isTile(i)?.051f:.116f;}
    static float height(int i){return isTile(i)?.057f:.032f;}
    static int target(float x,float y,float scale){
        for(int i=0;i<COUNT;i++)
            if(Math.abs(x-X[i]*scale)<=width(i)*scale*.5f&&Math.abs(y-y(i)*scale)<=height(i)*scale*.5f)return i;
        return -1;
    }
}
