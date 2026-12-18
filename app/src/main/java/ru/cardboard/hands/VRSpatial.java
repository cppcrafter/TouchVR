package ru.cardboard.hands;

/** Small, allocation-free column-major rigid-transform routines. */
final class VRSpatial {
    private VRSpatial() {}

    /** Capture by value once, never alias or refresh from the live camera pose. */
    static void anchorPanel(float[] panel,float[] camera) {
        System.arraycopy(camera,0,panel,0,16);
    }

    static float panelScale(float depth,float fov,float eyeAspect) {
        float halfHeight=Math.abs(depth)*(float)Math.tan(Math.toRadians(fov*.5f));
        return Math.max(.19f,Math.min(1.65f,Math.min(halfHeight*eyeAspect/.231f,halfHeight/.182f)));
    }

    static void translationInReference(float[] relative,float[] inverseReference,
                                       float x,float y,float z) {
        relative[12] = inverseReference[0]*x+inverseReference[4]*y+inverseReference[8]*z;
        relative[13] = inverseReference[1]*x+inverseReference[5]*y+inverseReference[9]*z;
        relative[14] = inverseReference[2]*x+inverseReference[6]*y+inverseReference[10]*z;
    }

    static void eyeView(float[] out,float[] camera,float eye) {
        for (int col=0;col<3;col++) {
            for (int row=0;row<3;row++) out[4*col+row]=camera[4*row+col];
            out[col*4+3]=0;
        }
        float x=camera[12],y=camera[13],z=camera[14];
        out[12]=-out[0]*x-out[4]*y-out[8]*z-eye;
        out[13]=-out[1]*x-out[5]*y-out[9]*z;
        out[14]=-out[2]*x-out[6]*y-out[10]*z;
        out[15]=1;
    }

    static float panelCoordinate(float[] panel,int axis,float x,float y,float z) {
        int i=axis*4;
        return panel[i]*(x-panel[12])+panel[i+1]*(y-panel[13])+panel[i+2]*(z-panel[14]);
    }

    static void transformJoints(float[] out,float[] transform,float[] camera) {
        for(int i=0;i<camera.length;i+=3) {
            float x=camera[i],y=camera[i+1],z=camera[i+2];
            out[i]=transform[0]*x+transform[4]*y+transform[8]*z+transform[12];
            out[i+1]=transform[1]*x+transform[5]*y+transform[9]*z+transform[13];
            out[i+2]=transform[2]*x+transform[6]*y+transform[10]*z+transform[14];
        }
    }
    // Ray is built in the reference world, then intersected in panel-local coordinates.
    // Index depth scales the ray but never acts as a click requirement.
    static boolean projectPointer(float[] out,float[] panel,float[] camera,float panelZ,float x,float y,float z) {
        float ox=VRSpatial.panelCoordinate(panel,0,camera[12],camera[13],camera[14]);
        float oy=VRSpatial.panelCoordinate(panel,1,camera[12],camera[13],camera[14]);
        float oz=VRSpatial.panelCoordinate(panel,2,camera[12],camera[13],camera[14]);
        float dx=VRSpatial.panelCoordinate(panel,0,x,y,z)-ox;
        float dy=VRSpatial.panelCoordinate(panel,1,x,y,z)-oy;
        float dz=VRSpatial.panelCoordinate(panel,2,x,y,z)-oz;
        if(dz>=-.018f)return false;
        float distance=(panelZ-oz)/dz;
        if(!(distance>0f&&distance<28f))return false;
        out[0]=ox+dx*distance;out[1]=oy+dy*distance;
        return Float.isFinite(out[0])&&Float.isFinite(out[1]);
    }

}
