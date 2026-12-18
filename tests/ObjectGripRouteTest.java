package ru.cardboard.hands;
final class ObjectGripRouteTest {
    private static int n;
    private static void check(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
    private static float[] hand(float x,float y,float z,float radians,float gap){
        float[] out=new float[63];
        for(int i=0;i<21;i++){out[i*3]=x;out[i*3+1]=y;out[i*3+2]=z;}
        float[] v={0,-.10f,-gap/2,0,.034f,-.043f,gap/2,0,0,-.046f,-.039f,-.059f};
        int[] joints={0,4,5,8,9,17};
        for(int i=0;i<joints.length;i++){
            float a=v[2*i],b=v[2*i+1];
            out[joints[i]*3]=x+(float)(a*Math.cos(radians)-b*Math.sin(radians));
            out[joints[i]*3+1]=y+(float)(a*Math.sin(radians)+b*Math.cos(radians));
        }
        return out;
    }
    public static void main(String[] args){
        FloatingErrors errors=new FloatingErrors();
        int i=errors.spawn(0,0,0);
        float x=errors.x(i),y=errors.y(i),z=errors.z(i);
        ObjectPinch grip=new ObjectPinch();VrGesture gesture=new VrGesture();
        long now=1_000_000_000;
        float[] hand=hand(x,y,z,0,.005f);
        gesture.update(hand,true,now);
        check(gesture.isDown()&&errors.updateTouch(x,y,z,true,true,hand),"real router capture pulse");
        float[] world={1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1},ray=new float[2];
        float handY=WindowGrip.y(6)*z/-.27f;
        check(VRSpatial.projectPointer(ray,world,world,-.27f,0,handY,z)&&WindowGrip.hit(6,ray[0],ray[1]),"move across window grip");
        for(int f=1;f<=8;f++){
            now+=25_000_000;
            float theta=f*(float)Math.PI/16f;
            hand=hand(0,handY,z,theta,.005f);
            gesture.update(hand,true,now);
            check(ObjectPinch.bypassUi(errors.heldIndex()>=0,false),"held model outranks window");
            check(errors.updateTouch(0,handY,z,grip.keep(hand,gesture.isDown(),now),false,hand),"model stays grabbed across window");
        }
        check(Math.abs(errors.rotation(i)[1])>.85f,"90 degree roll follows hand");
        float previous=errors.rotation(i)[1];
        hand=hand(0,handY,z,0,.09f);now+=25_000_000;gesture.update(hand,true,now);
        errors.updateTouch(0,handY,z,grip.keep(hand,gesture.isDown(),now),false,hand);
        check(errors.heldIndex()<0&&errors.rotation(i)[1]==previous,"opening above window releases without resetting angle");
        check(!ObjectPinch.bypassUi(false,false)&&ObjectPinch.bypassUi(false,true),"idle window remains available; hammer stays held");
        System.out.println("PASS "+n+" tracked pinch, window overlap, rotation and release route checks");
    }
}
