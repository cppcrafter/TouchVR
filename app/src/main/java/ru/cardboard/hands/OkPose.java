package ru.cardboard.hands;

/** Camera-basis independent OK pose classifier for the MediaPipe 21-point topology. */
final class OkPose {
    private OkPose() {}

    static boolean matches(float[] points, boolean holding) {
        if (!valid(points)) return false;
        float palm = palm(points);
        if (!(palm > 1e-6f)) return false;

        // Tips form the same small loop that is expected for OK. Pinching alone is
        // intentionally insufficient: a fist and a normal grab can also close the tips.
        float tipGap = dist(points,4,8);
        if (!(tipGap <= palm*(holding ? .32f : .25f))) return false;

        float minSegment=palm*.025f;
        float a=dist(points,5,6), b=dist(points,6,7), c=dist(points,7,8);
        if (!(a>minSegment && b>minSegment && c>minSegment))return false;
        float chordRatio=dist(points,5,8)/(a+b+c);
        if (!(chordRatio > .22f && chordRatio < (holding ? .96f : .92f))) return false;

        // Middle, ring and pinky must ALL visibly extend away from the palm. A
        // curled digit fails independently even if noise makes the tip gap tiny.
        for (int base=9; base<=17; base+=4)
            if (!extended(points,base,palm,holding)) return false;
        return true;
    }

    static boolean released(float[] points) {
        if (!valid(points))return false;
        float palm=palm(points);
        return palm>1e-6f && dist(points,4,8)>palm*.42f;
    }

    private static boolean extended(float[] p,int base,float palm,boolean holding) {
        int pip=base+1,dip=base+2,tip=base+3;
        float a=dist(p,base,pip), b=dist(p,pip,dip), c=dist(p,dip,tip);
        float min=palm*.023f;
        if (!(a>min && b>min && c>min))return false;
        float chord=dist(p,base,tip);
        if (!(chord>(a+b+c)*(holding?.83f:.88f)))return false;
        float bend=holding?.18f:.30f;
        if (!(dot(p,base,pip,pip,dip)>bend*a*b && dot(p,pip,dip,dip,tip)>bend*b*c))return false;
        float up=dist(p,0,base);
        return up>min && dot(p,base,tip,0,base)>up*palm*(holding?.25f:.34f);
    }

    private static boolean valid(float[] a) {
        if(a==null||a.length!=63)return false;
        for(float f:a)if(!Float.isFinite(f))return false;
        return true;
    }

    private static float palm(float[] p) {
        return (dist(p,0,9)+dist(p,5,17))*.5f;
    }

    private static float dist(float[] p,int a,int b) {
        return (float)Math.sqrt(dot(p,a,b,a,b));
    }

    private static float dot(float[] p,int a,int b,int c,int d) {
        a*=3;b*=3;c*=3;d*=3;
        return (p[b]-p[a])*(p[d]-p[c])
            +(p[b+1]-p[a+1])*(p[d+1]-p[c+1])
            +(p[b+2]-p[a+2])*(p[d+2]-p[c+2]);
    }
}
