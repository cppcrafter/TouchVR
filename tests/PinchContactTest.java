package ru.cardboard.hands;

final class PinchContactTest {
  private static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
  public static void main(String[] args){
    PinchContact c=new PinchContact();
    float[] h=new float[63],out=new float[3];
    h[12]=.02f;h[13]=.1f;h[14]=-.4f;
    h[24]=.04f;h[25]=.05f;h[26]=-.5f;
    h[36]=9;h[37]=9;h[38]=9;
    PinchContact.midpoint(out,h);
    ok(Math.abs(out[0]-.03f)<1e-6&&Math.abs(out[1]-.075f)<1e-6&&Math.abs(out[2]+.45f)<1e-6,"exact 3D thumb/index midpoint");
    ok(c.update(false,true,true)==PinchContact.NONE,"no target while open");
    ok(c.update(true,true,true)==PinchContact.OBJECT,"physical contact outranks menu ray");
    ok(c.update(true,false,true)==PinchContact.OBJECT,"hold can't turn into menu click");
    ok(c.update(false,false,true)==PinchContact.NONE,"release unlatches");
    ok(c.update(true,false,true)==PinchContact.MENU,"next pinch can click menu");
    ok(c.update(true,true,false)==PinchContact.MENU,"menu pinch can't become grab");
    c.reset();ok(c.owner()==PinchContact.NONE,"source loss clears owner");
    ok(c.update(true,false,false)==PinchContact.OBJECT,"no floating UI action");
    System.out.println("PASS 9 3D contact/priority assertions");
  }
}
