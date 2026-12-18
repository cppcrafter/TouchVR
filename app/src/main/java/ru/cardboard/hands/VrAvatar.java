package ru.cardboard.hands;

/** Small, recognizable observer-only avatar: matte head, wraparound headset and tinted optical caps. */
final class VrAvatar {
    interface Sink {
        /** Transform is borrowed until this call returns; dimensions are full extents. */
        void part(float[] localToWorld,boolean sphere,float sx,float sy,float sz,
                  float r,float g,float b);
    }
    private final float[] at=new float[16];
    void render(float[] head,Sink sink){
        if(head==null||head.length<16||sink==null)return;
        for(float c:head)if(!Float.isFinite(c))return;
        System.arraycopy(head,0,at,0,16);
        part(head,sink,true,0,-.013f,.011f,.170f,.216f,.183f,.71f,.55f,.43f);
        part(head,sink,true,0,.014f,.012f,.177f,.047f,.190f,.091f,.123f,.148f);
        // The goggles protrude in head-forward (-Z); both caps can be read from an oblique angle.
        part(head,sink,true,0,.012f,-.076f,.195f,.098f,.088f,.101f,.167f,.201f);
        part(head,sink,false,0,.011f,-.095f,.154f,.054f,.022f,.133f,.232f,.276f);
        part(head,sink,true,-.044f,.014f,-.113f,.076f,.063f,.026f,.20f,.51f,.59f);
        part(head,sink,true,.044f,.014f,-.113f,.076f,.063f,.026f,.20f,.51f,.59f);
        part(head,sink,true,-.061f,.026f,-.125f,.025f,.012f,.003f,.52f,.83f,.83f);
        part(head,sink,true,.027f,.026f,-.125f,.025f,.012f,.003f,.52f,.83f,.83f);
    }

    private void part(float[] h,Sink sink,boolean sphere,float x,float y,float z,
                      float sx,float sy,float sz,float r,float g,float b){
        at[12]=h[12]+h[0]*x+h[4]*y+h[8]*z;
        at[13]=h[13]+h[1]*x+h[5]*y+h[9]*z;
        at[14]=h[14]+h[2]*x+h[6]*y+h[10]*z;
        sink.part(at,sphere,sx,sy,sz,r,g,b);
    }
}
