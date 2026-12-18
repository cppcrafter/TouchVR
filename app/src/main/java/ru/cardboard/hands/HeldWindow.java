package ru.cardboard.hands;

/** One gesture owns this world-space transform. Eye movement by itself never moves the pane. */
final class HeldWindow {
    static final float DEFAULT_CENTER_Z = -.27f;
    static final float MIN_DISTANCE = .13f;
    static final float MAX_DISTANCE = 3.20f;

    private boolean held,facingStarted;
    private final float[] initialBasis=new float[12];
    private float localX,localY,localZ,orbitEyeX,orbitEyeZ,facingYaw;
    private float startX,startY,startZ,lastX,lastY,lastZ;
    private float anchorX,anchorY,anchorZ,centerX,centerY,centerZ;
    private float priorCenterX,priorCenterY,priorCenterZ;

    boolean grab(float[] pose,float handX,float handY,float handZ) {
        return grab(pose,handX,handY,handZ,0,0,DEFAULT_CENTER_Z);
    }

    boolean grab(float[] pose,float handX,float handY,float handZ,
                 float localCenterX,float localCenterY,float localCenterZ) {
        // Keep the initial offset intact even if the input system repeats its press event.
        if(held||pose==null||pose.length<16||!finite(handX,handY,handZ)||
            !finite(localCenterX,localCenterY,localCenterZ))return false;
        for(int i=0;i<16;i++)if(!Float.isFinite(pose[i]))return false;
        float cx=pose[0]*localCenterX+pose[4]*localCenterY+pose[8]*localCenterZ+pose[12];
        float cy=pose[1]*localCenterX+pose[5]*localCenterY+pose[9]*localCenterZ+pose[13];
        float cz=pose[2]*localCenterX+pose[6]*localCenterY+pose[10]*localCenterZ+pose[14];
        if(!finite(cx,cy,cz))return false;
        startX=lastX=handX;startY=lastY=handY;startZ=lastZ=handZ;
        anchorX=pose[12];anchorY=pose[13];anchorZ=pose[14];
        centerX=priorCenterX=cx;centerY=priorCenterY=cy;centerZ=priorCenterZ=cz;
        localX=localCenterX;localY=localCenterY;localZ=localCenterZ;
        System.arraycopy(pose,0,initialBasis,0,12);
        facingStarted=false;facingYaw=0;
        held=true;
        return true;
    }

    /** Writes only translation; callers and pointer math share the exact same resulting pose. */
    boolean move(float[] pose,float x,float y,float z,float eyeX,float eyeY,float eyeZ) {
        if(!held||pose==null||pose.length<16||!finite(x,y,z)||!finite(eyeX,eyeY,eyeZ))return false;
        if(x==lastX&&y==lastY&&z==lastZ)return false;
        float dx=x-startX,dy=y-startY,dz=z-startZ;
        double vx=(double)centerX+dx-eyeX,vy=(double)centerY+dy-eyeY,vz=(double)centerZ+dz-eyeZ;
        double length=Math.sqrt(vx*vx+vy*vy+vz*vz);
        if(!Double.isFinite(length))return false;
        if(length<MIN_DISTANCE||length>MAX_DISTANCE){
            if(length<MIN_DISTANCE){
                // Hold the previously rendered ray until we leave the near sphere. In
                // particular a marker moving very near the eye cannot flip the window.
                vx=(double)priorCenterX-eyeX;vy=(double)priorCenterY-eyeY;vz=(double)priorCenterZ-eyeZ;
                length=Math.sqrt(vx*vx+vy*vy+vz*vz);
                if(length<1e-5){vx=0;vy=0;vz=-1;length=1;}
                length=MIN_DISTANCE/length;
            }else length=MAX_DISTANCE/length;
            dx=(float)(eyeX+vx*length-centerX);
            dy=(float)(eyeY+vy*length-centerY);
            dz=(float)(eyeZ+vz*length-centerZ);
        }
        float px=anchorX+dx,py=anchorY+dy,pz=anchorZ+dz;
        if(!finite(px,py,pz))return false;
        pose[12]=px;pose[13]=py;pose[14]=pz;
        priorCenterX=centerX+dx;priorCenterY=centerY+dy;priorCenterZ=centerZ+dz;
        lastX=x;lastY=y;lastZ=z;
        return true;
    }

    /** Optional upright yaw follows the window's orbit about the grab-time eye, not the current head. */
    boolean moveFacing(float[] pose,float x,float y,float z,float eyeX,float eyeY,float eyeZ) {
        if(!held||pose==null||pose.length<16||!finite(x,y,z)||!finite(eyeX,eyeY,eyeZ))return false;
        if(!facingStarted){
            orbitEyeX=eyeX;orbitEyeZ=eyeZ;
            facingStarted=true;
        }
        boolean moved=move(pose,x,y,z,eyeX,eyeY,eyeZ);
        float fromX=centerX-orbitEyeX,fromZ=centerZ-orbitEyeZ;
        float toX=priorCenterX-orbitEyeX,toZ=priorCenterZ-orbitEyeZ;
        if(fromX*fromX+fromZ*fromZ<.0025f||toX*toX+toZ*toZ<.0025f)return moved;
        double target=Math.atan2(toX,toZ)-Math.atan2(fromX,fromZ);
        float step=(float)Math.atan2(Math.sin(target-facingYaw),Math.cos(target-facingYaw));
        if(Math.abs(step)<.0001f&&!moved)return false;
        facingYaw+=Math.max(-.085f,Math.min(.085f,step));
        float sine=(float)Math.sin(facingYaw),cosine=(float)Math.cos(facingYaw);
        for(int i=0;i<12;i+=4){
            pose[i]=cosine*initialBasis[i]+sine*initialBasis[i+2];
            pose[i+1]=initialBasis[i+1];
            pose[i+2]=-sine*initialBasis[i]+cosine*initialBasis[i+2];
            pose[i+3]=initialBasis[i+3];
        }
        // Spin around the pane centre (not around local origin in front of the pane).
        pose[12]=priorCenterX-(pose[0]*localX+pose[4]*localY+pose[8]*localZ);
        pose[13]=priorCenterY-(pose[1]*localX+pose[5]*localY+pose[9]*localZ);
        pose[14]=priorCenterZ-(pose[2]*localX+pose[6]*localY+pose[10]*localZ);
        return true;
    }

    void release(){held=false;}
    boolean isHeld(){return held;}
    private static boolean finite(float x,float y,float z){
        return Float.isFinite(x)&&Float.isFinite(y)&&Float.isFinite(z);
    }
}
