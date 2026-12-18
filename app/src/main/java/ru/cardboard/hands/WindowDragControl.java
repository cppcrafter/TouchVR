package ru.cardboard.hands;

/** Input capture, loss recovery and stable movement for one world-anchored window. */
final class WindowDragControl {
    static final int NONE=-1, HAND=0, PAD=1;
    private static final long DWELL=24_000_000L, REMEMBER=140_000_000L, LOSS_GRACE=135_000_000L;
    private final HeldWindow motion=new HeldWindow();
    private int owner=NONE, aimSource=NONE;
    private boolean inhibited, lost;
    private long firstAim=-1L,lastAim=-1L,lastTracked, lastMove;
    private float fx,fy,fz,cx,cy,cz;

    boolean isHeld(){return motion.isHeld();}
    void reset(){release(true);}

    private void clearAim(){firstAim=lastAim=-1L;aimSource=NONE;}
    private void release(boolean inhibit){
        motion.release(); owner=NONE; lost=false; inhibited=inhibit; clearAim();
    }

    /**
     * Call once per frame before menu or scene hit tests. True consumes the frame, including
     * during brief tracking loss and the release frame. A valid open input releases immediately.
     */
    boolean updateHeld(long now,int source,boolean valid,boolean down,float[] pose,
                       float x,float y,float z,float ex,float ey,float ez) {
        valid&=source!=NONE&&finite(x,y,z)&&finite(ex,ey,ez);
        if(!isHeld()){
            if(valid&&!down)inhibited=false;
            if(!valid&&lastAim>=0&&now-lastAim>REMEMBER)clearAim();
            return false;
        }
        if(!valid){
            lost=true;
            if(now-lastTracked>LOSS_GRACE)release(true);
            return true;
        }
        if(source!=owner){
            release(true);
            return true;
        }
        if(!down){
            release(false);
            return true;
        }
        if(now-lastTracked>LOSS_GRACE){
            release(true);
            return true;
        }
        lastTracked=now;
        if(lost){
            // Preserve the currently rendered transform; the newly seen hand becomes the
            // reference for subsequent deltas instead of applying an unobserved leap.
            motion.release();
            if(!motion.grab(pose,x,y,z,cx,cy,cz)){release(true);return true;}
            fx=x;fy=y;fz=z;lastMove=now;lost=false;
            motion.moveFacing(pose,fx,fy,fz,ex,ey,ez);
            return true;
        }
        float dt=Math.min(.037f,Math.max(0,(now-lastMove)*1e-9f));
        lastMove=now;
        if(dt<=0)return true;
        float dx=x-fx,dy=y-fy,dz=z-fz;
        float distance=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(!Float.isFinite(distance))return true;
        if(distance>.0015f){
            float alpha=1f-(float)Math.exp(-dt/(owner==HAND?.026f:.018f));
            float step=Math.min(alpha,3.8f*dt/distance);
            fx+=dx*step;fy+=dy*step;fz+=dz*step;
        }
        motion.moveFacing(pose,fx,fy,fz,ex,ey,ez);
        return true;
    }

    /**
     * After hit tests, feed a steady open-hand hover and then the closing edge. An explicit pad
     * press may acquire the currently hit grip immediately, without requiring hand dwell.
     */
    boolean offer(long now,int source,boolean valid,boolean down,boolean edge,
                  boolean onGrip,boolean clearOfOtherTarget,float[] pose,
                  float x,float y,float z,float localX,float localY,float localZ) {
        if(isHeld()||!valid||source==NONE||!finite(x,y,z))return false;
        if(!down){
            inhibited=false;
            if(onGrip){
                if(aimSource!=source||lastAim<0||now-lastAim>REMEMBER){firstAim=now;aimSource=source;}
                lastAim=now;
            }else if(!clearOfOtherTarget||lastAim>=0&&now-lastAim>REMEMBER)clearAim();
            return false;
        }
        if(!edge||inhibited)return false;
        boolean deliberate=source==PAD?onGrip:
            aimSource==HAND&&firstAim>=0&&lastAim-firstAim>=DWELL&&now-lastAim<=REMEMBER
              &&(onGrip||clearOfOtherTarget);
        clearAim();
        inhibited=true;
        if(!deliberate||!motion.grab(pose,x,y,z,localX,localY,localZ))return false;
        owner=source;lastTracked=lastMove=now;lost=false;
        fx=x;fy=y;fz=z;cx=localX;cy=localY;cz=localZ;
        return true;
    }

    private static boolean finite(float x,float y,float z){
        return Float.isFinite(x)&&Float.isFinite(y)&&Float.isFinite(z);
    }
}
