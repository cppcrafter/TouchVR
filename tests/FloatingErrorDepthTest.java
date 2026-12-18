package ru.cardboard.hands;

public final class FloatingErrorDepthTest {
    private static float[] hand(float radians,int frame) {
        float[] joints=new float[63];
        int[] offsets={0,15,27,39,51};
        float[] xx={0,.038f,.007f,-.019f,-.039f},yy={0,.07f,.076f,.072f,.060f};
        for(int j=0;j<offsets.length;j++){
            int k=offsets[j];float jitter=.0008f*(float)Math.sin(frame*.9f+j);
            joints[k]=.01f+xx[j]*(float)Math.cos(radians)+jitter;
            joints[k+1]=-.05f+yy[j];
            joints[k+2]=-.48f-xx[j]*(float)Math.sin(radians)+jitter;
        }
        return joints;
    }
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
    public static void main(String[] args){
        FloatingErrors f=new FloatingErrors();f.spawn(0,0,0);
        float x=f.x(0),y=f.y(0),z=f.z(0);
        check(f.updateTouch(x,y,z,true,true,hand(0,0)),"3D pinch edge acquires");
        for(int i=1;i<=12;i++)f.updateTouch(x,y,z,true,false,hand(i*.1f,i));
        check(f.rotation(0)[2]<-.85f,"gradual noisy depth rotation follows the actual palm");
        float depth=f.rotation(0)[2], axis=f.rotation(0)[0];
        f.updateTouch(x,y,z,true,false,hand(4.3f,13));
        check(f.rotation(0)[2]==depth&&f.rotation(0)[0]==axis,"single-frame flipped palm does not rotate the model");
        f.updateTouch(x,y,z,true,false,hand(1.33f,14));
        check(f.rotation(0)[2]<depth,"normal samples resume rotation after isolated flip");
        depth=f.rotation(0)[2];axis=f.rotation(0)[0];
        f.updateTouch(x,y,z,true,false,hand(4.40f,15));
        f.updateTouch(x,y,z,true,false,hand(4.41f,16));
        check(f.rotation(0)[2]==depth&&f.rotation(0)[0]==axis,"stable new basis rebases without visual jump");
        f.updateTouch(x,y,z,true,false,hand(4.65f,17));
        check(Math.abs(f.rotation(0)[0]-axis)>.12f,"continues rotating after stable rebase");
        depth=f.rotation(0)[2];axis=f.rotation(0)[0];
        f.updateTouch(x,y,z,false,false,hand(5f,18));
        check(f.heldIndex()==-1&&f.rotation(0)[2]==depth,"release preserves exact angle");
        f.updateTouch(x,y,z,true,true,hand(.2f,19));
        check(f.rotation(0)[2]==depth&&f.rotation(0)[0]==axis,"recapture establishes relative orientation without snap");
    }
}
