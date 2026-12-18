package ru.cardboard.hands;
final class LibraryLayoutTest {
    private static void require(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        for(float scale:new float[]{.45f,1f,1.55f})for(int i=0;i<LibraryLayout.COUNT;i++)
            require(LibraryLayout.target(scale*LibraryLayout.x(i),scale*LibraryLayout.y(i),scale)==i,"visible target "+i);
        for(int i=0;i<LibraryLayout.COUNT;i++){
            float x=LibraryLayout.x(i),y=LibraryLayout.y(i),w=LibraryLayout.width(i),h=LibraryLayout.height(i);
            require(Math.abs(x)+w/2<=LibraryLayout.WIDTH/2 &&
                    Math.abs(y-LibraryLayout.CENTER_Y)+h/2<=LibraryLayout.HEIGHT/2,"target fits card "+i);
            for(int j=i+1;j<LibraryLayout.COUNT;j++)
                require(Math.abs(x-LibraryLayout.x(j))>(w+LibraryLayout.width(j))/2 ||
                        Math.abs(y-LibraryLayout.y(j))>(h+LibraryLayout.height(j))/2,"targets do not overlap "+i+","+j);
        }
        require(LibraryLayout.isTile(LibraryLayout.CAMERA) && !LibraryLayout.isTile(LibraryLayout.RECORD),"camera and media controls");
        require(LibraryLayout.target(0,-.091f,1)==-1,"row gap not clickable");
        require(LibraryLayout.target(0,-.116f,1)==-1,"record/exit gap not clickable");
        require(LibraryLayout.target(0,.019f,1)==-1,"drag strip not clickable as an app");
        require(LibraryLayout.target(.20f,-.058f,1)==-1,"not outside dock");
        float[] h=new float[63],index=new float[3],mid=new float[3];
        h[12]=.06f;h[13]=.02f;h[14]=-.44f;h[24]=.10f;h[25]=.04f;h[26]=-.46f;
        PinchContact.indexTip(index,h);PinchContact.midpoint(mid,h);
        require(index[0]==.10f&&index[1]==.04f&&index[2]==-.46f,"cursor uses exactly index fingertip");
        require(Math.abs(mid[0]-.08f)<1e-6&&Math.abs(mid[1]-.03f)<1e-6,"pinch contact stays independent");
        h[12]=-.06f;PinchContact.indexTip(index,h);
        require(index[0]==.10f,"thumb doesn't redirect pointer");
        System.out.println("PASS compact Library hit, index pointer and pinch separation checks");
    }
}
