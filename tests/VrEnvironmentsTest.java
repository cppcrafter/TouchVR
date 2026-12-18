package ru.cardboard.hands;
public final class VrEnvironmentsTest implements VrEnvironments.Sink {
    private int boxes,orbs,brightRed;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static void rgb(float x){check(Float.isFinite(x)&&x>=0&&x<=1,"color");}
    private static void shape(float x,float y,float z,float sx,float sy,float sz,float r,float g,float b) {
        check(Float.isFinite(x)&&Float.isFinite(y)&&z<0,"placement");
        check(sx>0&&sy>0&&sz>0,"dimensions");
        check(z+sz*.5f<-1&&z-sz*.5f>-9,"clear UI and far plane");
        rgb(r);rgb(g);rgb(b);
    }
    public void box(float x,float y,float z,float sx,float sy,float sz,float yaw,float r,float g,float b){
        shape(x,y,z,sx,sy,sz,r,g,b);boxes++;
        if(r>.65f&&g<.08f&&b<.10f)brightRed++;
        check(Float.isFinite(yaw),"yaw");
    }
    public void sphere(float x,float y,float z,float sx,float sy,float sz,float r,float g,float b){
        shape(x,y,z,sx,sy,sz,r,g,b);orbs++;
    }
    public static void main(String[] args){
        float[] sky=new float[3];
        for(int scene=0;scene<3;scene++){
            VrEnvironments.sky(scene,sky);
            for(float c:sky)rgb(c);
            VrEnvironmentsTest sink=new VrEnvironmentsTest();
            VrEnvironments.render(scene,sink);
            check(sink.boxes+sink.orbs>=20&&sink.boxes+sink.orbs<=64,"bounded draw count");
            check(scene==2?sink.orbs==0&&sink.brightRed>=10:sink.orbs>20,"distinct shapes");
            System.out.println(scene+": "+sink.boxes+" boxes, "+sink.orbs+" ellipsoids");
        }
        float[] fallback=new float[3];VrEnvironments.sky(99,fallback);VrEnvironments.sky(0,sky);
        check(java.util.Arrays.equals(sky,fallback),"invalid preference fallback");
    }
}
