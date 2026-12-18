package ru.cardboard.hands;
import java.nio.FloatBuffer;
final class VrGestureSkeletonTest {
  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
  public static void main(String[] args) {
    float[] p=new float[63];p[27]=.10f;p[15]=-.04f;p[51]=.04f;
    p[12]=.04f;p[24]=.062f;
    VrGesture g=new VrGesture();
    g.update(p,true,10_000_000);
    check(g.isDown(),"relaxed thumb/index press starts immediately");
    p[24]=.072f;g.update(p,true,30_000_000);
    check(g.isDown()&&g.started()==10_000_000,"hysteresis tolerates close pinch jitter");
    p[24]=.10f;g.update(p,true,50_000_000);
    check(!g.isDown(),"release rearms click");
    p[24]=.062f;g.update(p,true,80_000_000);
    check(g.isDown()&&g.started()==80_000_000,"new click after release");
    g.update(null,false,120_000_000);check(g.isDown(),"tracking-gap grace");
    g.update(null,false,311_000_000);check(!g.isDown(),"lost tracking eventually releases");
    check(!g.feedback(true,true,false),"reacquisition starts neutral");
    g.update(p,true,325_000_000);
    check(!g.isDown()&&!g.feedback(true,true,false),"closed hand after long loss cannot flash or fire");
    p[24]=.10f;g.update(p,true,340_000_000);
    check(!g.feedback(true,true,false),"open hand hovering stays white");
    p[24]=.062f;g.update(p,true,355_000_000);
    check(g.feedback(true,true,false),"rearmed valid press permitted");
    check(!g.feedback(false,true,false),"loss clears visual feedback immediately");
    check(!g.feedback(true,false,false),"uncaptured target cannot tint pointer");
    check(!g.feedback(true,true,true),"consumed click clears feedback");
    g.cancelUntilRelease();
    g.update(p,true,370_000_000);
    check(!g.feedback(true,true,false),"scene transition while held stays white");
    p[24]=.10f;g.update(p,true,390_000_000);
    p[24]=.062f;g.update(p,true,410_000_000);
    check(g.feedback(true,true,false),"scene transition rearms on release");
    FloatBuffer out=FloatBuffer.allocate(VrSkeleton.VERTICES*6);
    VrSkeleton.fill(out,p);
    check(VrSkeleton.BONES.length>=40&&out.remaining()==VrSkeleton.VERTICES*6,"full skeleton upload");
    check(out.get(VrSkeleton.BONES.length*6+9*6)==.10f,"center palm joint retained");
    System.out.println("PASS 17 pointer feedback, gesture and skeleton checks");
  }
}
