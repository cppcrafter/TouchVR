package ru.cardboard.hands;
final class SceneMenuLayoutTest {
    public static void main(String[] args){
        int n=0;
        for(boolean mode:new boolean[]{false,true}){
            for(int i=0;i<SceneMenuLayout.count(mode);i++){
                float x=SceneMenuLayout.x(mode,i),y=SceneMenuLayout.y(mode,i);
                if(SceneMenuLayout.target(mode,x,y)!=i)throw new AssertionError("inaccessible control "+i);
                n++;
            }
            if(SceneMenuLayout.target(mode,.2f,.1f)!=-1)throw new AssertionError("blank area");
            n++;
        }
        System.out.println("PASS "+n+" environments and model menu hit checks");
    }
}
