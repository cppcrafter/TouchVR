package ru.cardboard.hands;
public final class VrControllerTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args){
  VrInput a=new VrInput();
  a.update(VrInput.HAND,true,false,false);check(a.source==VrInput.HAND,"hand mode uses hand");
  a.update(VrInput.MARKER,true,true,true);check(a.source==VrInput.MARKER&&a.edge,"marker mode and new select");
  a.update(VrInput.MARKER,true,false,true);check(!a.edge&&!a.pad,"held key cannot activate other input");
  a.update(VrInput.MARKER,true,true,true);check(!a.edge&&!a.pad,"return of tag does not repeat held button");
  a.update(VrInput.MARKER,false,true,false);a.update(VrInput.MARKER,false,true,true);check(a.edge&&a.pad,"release rearms");
  a.inhibit();a.update(VrInput.MARKER,false,true,true);check(!a.pad,"transition hold ignored");
  a.update(VrInput.MARKER,true,false,false);check(a.source==VrInput.NONE,"marker-only no hand fallback");
  a.update(VrInput.HAND,false,true,true);check(a.source==VrInput.NONE&&!a.edge,"hand-only no marker fallback");
  SimplePhysicsEngine p=new SimplePhysicsEngine();
  SimplePhysicsEngine.Cube obj=p.cubes[0];
  int target=p.markerTarget(obj.x,obj.y,obj.z,0,0,0);check(target>=0,"ray sees an object");
  obj=p.cubes[target];float x=obj.x,y=obj.y,z=obj.z;
  p.stepMarker(.016f,x,y,z,0,0,0,true,true);check(p.heldIndex()>=0,"press grabs target");
  obj=p.cubes[p.heldIndex()];float fy=obj.y;
  p.stepMarker(.016f,x,y+.08f,z,0,0,0,true,false);check(obj.y>fy+.06f,"held object follows card");
  p.stepMarker(.016f,x,y+.08f,z,0,0,0,false,false);check(p.heldIndex()<0,"keyup releases object");
  p.reset();obj=p.cubes[0];p.stepMarker(.016f,obj.x,obj.y,obj.z,0,0,0,true,true);
  check(p.heldIndex()>=0,"another grab");
  p.stepMarker(.016f,Float.NaN,0,0,0,0,0,true,false);check(p.heldIndex()<0,"loss drops immediately");
  p.reset();obj=p.cubes[0];p.stepMarker(.016f,obj.x,obj.y,obj.z,0,0,0,true,true);
  check(p.heldIndex()>=0,"acquire before switching");
  p.cancelInput();check(p.heldIndex()<0,"source switch cancels grab");
  System.out.println("PASS 16 marker input, switching, gamepad and grab assertions");
 }
}
