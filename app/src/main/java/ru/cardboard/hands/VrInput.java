package ru.cardboard.hands;
/** Renderer-thread arbitration. A held pad button cannot click after a lost/replaced aim. */
final class VrInput {
    static final int NONE=-1,HAND=0,MARKER=1;
    int source=NONE;
    boolean changed, pad, edge;
    private boolean needsRelease, previousPad;
    void update(int mode,boolean hand,boolean marker,boolean button) {
        int next=mode==MARKER?(marker?MARKER:NONE):(hand?HAND:NONE);
        changed=next!=source;
        if(changed && previousPad && button)needsRelease=true;
        if(!button)needsRelease=false;
        source=next;
        pad=next!=NONE&&button&&!needsRelease;
        edge=pad&&!previousPad;
        previousPad=button;
    }
    void inhibit(){needsRelease=true;pad=edge=false;}
}
