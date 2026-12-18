package ru.cardboard.hands;

/** A room-fixed mono recording viewpoint. Head rotations never move a placed station. */
final class SpectatorCamera {
    static final float FOV_DEGREES=62f;
    private static final float SIDE=.70f, UP=.24f, FRONT=.28f;
    private final float[] matrix=new float[16];
    private float x,y,z;
    private boolean placed;

    boolean place(float[] head){
        if(!valid(head))return false;
        // Project heading to the floor, avoiding odd placement when user looks down.
        float rx=head[0], rz=head[2], n=(float)Math.hypot(rx,rz);
        if(n<.08f){rx=head[10];rz=-head[8];n=(float)Math.hypot(rx,rz);}
        if(n<.08f){rx=1;rz=0;}else{rx/=n;rz/=n;}
        return place(head,head[12]+SIDE*rx+FRONT*rz,head[13]+UP,
            head[14]+SIDE*rz-FRONT*rx,rx,rz);
    }

    /** Put the camera at the absolute position and aim it at the player and their play area. */
    boolean place(float[] head,float x,float y,float z){
        if(!valid(head))return false;
        float rx=head[0],rz=head[2],n=(float)Math.hypot(rx,rz);
        if(n<.08f){rx=head[10];rz=-head[8];n=(float)Math.hypot(rx,rz);}
        if(n<.08f){rx=1;rz=0;}else{rx/=n;rz/=n;}
        return place(head,x,y,z,rx,rz);
    }
    private boolean place(float[] head,float x,float y,float z,float rightX,float rightZ){
        if(!finite(x,y,z))return false;
        float headDist=(float)Math.sqrt(sq(x-head[12])+sq(y-head[13])+sq(z-head[14]));
        if(!(headDist>=.28f&&headDist<=5f))return false;
        float fx=head[12]+.20f*rightZ-x,fy=head[13]-.085f-y,fz=head[14]-.20f*rightX-z;
        float f=(float)Math.sqrt(sq(fx)+sq(fy)+sq(fz));
        if(f<.12f)return false;
        fx/=f;fy/=f;fz/=f;
        float sx=-fz,sy=0,sz=fx,n=(float)Math.hypot(sx,sz);
        if(n<.001f){
            sx=fy;sy=-fx;sz=0;n=(float)Math.hypot(sx,sy);
            if(n<.001f)return false;
        }
        sx/=n;sy/=n;sz/=n;
        float ux=sy*fz-sz*fy,uy=sz*fx-sx*fz,uz=sx*fy-sy*fx;
        matrix[0]=sx;matrix[4]=sy;matrix[8]=sz;matrix[12]=-(sx*x+sy*y+sz*z);
        matrix[1]=ux;matrix[5]=uy;matrix[9]=uz;matrix[13]=-(ux*x+uy*y+uz*z);
        matrix[2]=-fx;matrix[6]=-fy;matrix[10]=-fz;matrix[14]=fx*x+fy*y+fz*z;
        matrix[3]=matrix[7]=matrix[11]=0;matrix[15]=1;
        this.x=x;this.y=y;this.z=z;placed=true;
        return true;
    }

    boolean view(float[] out,float[] head){
        if(out==null||out.length<16||(!placed&&!place(head)))return false;
        System.arraycopy(matrix,0,out,0,16);
        return true;
    }

    boolean isPlaced(){return placed;}
    void reset(){placed=false;}
    float x(){return x;} float y(){return y;} float z(){return z;}
    private static float sq(float v){return v*v;}
    private static boolean finite(float a,float b,float c){
        return Float.isFinite(a)&&Float.isFinite(b)&&Float.isFinite(c);
    }
    private static boolean valid(float[] h){
        return h!=null&&h.length>=16&&finite(h[12],h[13],h[14])&&finite(h[0],h[2],h[8])&&Float.isFinite(h[10]);
    }
}
