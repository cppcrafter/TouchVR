package ru.cardboard.hands;

/** Drag offset stays anchored to the palm in panel-local metres, including depth. */
final class VrWindowPose {
    float x,y,z=-.28f;
    private float offsetX,offsetY,offsetZ;
    private boolean anchored;
    void release(){anchored=false;}
    void center(){x=y=0f;release();}
    void move(float px,float py,float pz,float uiScale){
        if(!Float.isFinite(px)||!Float.isFinite(py)||!Float.isFinite(pz))return;
        if(!anchored){offsetX=x-px;offsetY=y-py;offsetZ=z-pz;anchored=true;return;}
        z=clamp(pz+offsetZ,-.78f,-.20f);
        float depth=Math.abs(z)/.28f;
        x=clamp(px+offsetX,-.145f*uiScale*depth,.145f*uiScale*depth);
        y=clamp(py+offsetY,-.115f*uiScale*depth,.115f*uiScale*depth);
    }
    float width(float uiScale){return .326f*uiScale*(Math.abs(z)/.28f);}
    float height(float uiScale){return width(uiScale)*.7375f;}
    float u(float px,float scale){return .5f+(px-x)/width(scale);}
    float v(float py,float scale){return .5f-(py-y)/height(scale);}
    private static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
}
