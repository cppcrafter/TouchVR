package ru.cardboard.hands;

public final class HandAlignmentTest {
    public static void main(String[] args) {
        float[] sample=hand(.13f,-.03f);
        float[] moved=HandAlignment.apply(sample,-.13f,.03f);
        require(Math.abs(HandAlignment.palm(moved,0))<.0001f,"horizontal correction");
        require(Math.abs(HandAlignment.palm(moved,1))<.0001f,"vertical correction");
        require(sample[0]==.13f&&moved[2]==sample[2],"input and Z unchanged");
        require(HandAlignment.apply(null,0,0)==null,"lost hand");
        require(HandAlignment.apply(sample,0,0)==sample,"no correction does not allocate");
        HandAlignment.Calibration c=new HandAlignment.Calibration();
        long start=8_000_000_000L;
        float[] result=null;
        for(int i=0;i<55;i++){
            float[] offset=hand(i==25?.42f:.13f,-.03f);
            float[] r=c.add(offset,start+i*60_000_000L);
            if(r!=null){
                require(i>=45,"allow user aiming time");
                require(result==null,"only one capture");
                result=r;
            }
        }
        require(result!=null&&Math.abs(result[0]+.13f)<.001f&&Math.abs(result[1]-.03f)<.001f,"median rejects outlier");
        c=new HandAlignment.Calibration();
        for(int i=0;i<70;i++)require(c.add(hand(i%2==0?-.1f:.1f,0),start+i*65_000_000L)==null,"reject moving hand");
        require(HandAlignment.bounded(100,.3f)==.3f&&HandAlignment.bounded(Float.NaN,.3f)==0,"bound invalid correction");
        System.out.println("PASS: hand alignment, no mutation, stable median, motion rejection, single capture and bounds");
    }
    private static float[] hand(float x,float y){
        float[] out=new float[63];
        for(int i=0;i<63;i+=3){out[i]=x;out[i+1]=y;out[i+2]=-.5f;}return out;
    }
    private static void require(boolean yes,String what){if(!yes)throw new AssertionError(what);}
}
