package ru.cardboard.hands;
final class SceneMenuLayout {
    static final float H=.042f;
    static int count(boolean models){return models?3:5;}
    static float x(boolean models,int i){return models?(i==1?0f:i==0?-.083f:.083f):i==4?0f:(i%2==0?-.078f:.078f);}
    static float y(boolean models,int i){return models?(i==1?.052f:.106f):i==4?-.067f:i<2?.052f:-.004f;}
    static float w(boolean models,int i){return models?(i==1?.255f:.142f):i==4?.113f:.145f;}
    static int target(boolean models,float x,float y){
        for(int i=0;i<count(models);i++)
            if(Math.abs(x-x(models,i))<=w(models,i)*.5f&&Math.abs(y-y(models,i))<=H*.5f)return i;
        return -1;
    }
}
