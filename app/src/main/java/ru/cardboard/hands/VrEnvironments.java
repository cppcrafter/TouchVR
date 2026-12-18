package ru.cardboard.hands;

/** Low-poly decorative scenery. All mesh placements are built once, not per eye/frame. */
final class VrEnvironments {
    static final int BLACK_HOLE=0, HEAVEN=1, GALLERY=2;
    private static final float[][] SKY={{.014f,.018f,.051f},{.45f,.65f,.84f},{.83f,.85f,.87f}};

    interface Sink {
        void box(float x,float y,float z,float sx,float sy,float sz,float yawRadians,float r,float g,float b);
        void sphere(float x,float y,float z,float sx,float sy,float sz,float r,float g,float b);
    }

    private static final float SCENE_SCALE=.35f; // Stay inside the renderer's 9 m far plane.
    private static final class Object3D {
        final boolean sphere;
        final float x,y,z,sx,sy,sz,yaw,r,g,b;
        Object3D(boolean sphere,float x,float y,float z,float sx,float sy,float sz,float yaw,float r,float g,float b){
            this.sphere=sphere;this.x=x*SCENE_SCALE;this.y=y*SCENE_SCALE;this.z=z*SCENE_SCALE;
            this.sx=sx*SCENE_SCALE;this.sy=sy*SCENE_SCALE;this.sz=sz*SCENE_SCALE;
            this.yaw=yaw;this.r=r;this.g=g;this.b=b;
        }
    }
    private static final Object3D[][] SCENES={blackHole(),heaven(),gallery()};
    private static int index(int env){return env>=0&&env<SKY.length?env:BLACK_HOLE;}
    static void sky(int env,float[] rgb){
        float[] color=SKY[index(env)];
        rgb[0]=color[0];rgb[1]=color[1];rgb[2]=color[2];
    }
    static void render(int env,Sink sink){
        for(Object3D p:SCENES[index(env)]){
            if(p.sphere)sink.sphere(p.x,p.y,p.z,p.sx,p.sy,p.sz,p.r,p.g,p.b);
            else sink.box(p.x,p.y,p.z,p.sx,p.sy,p.sz,p.yaw,p.r,p.g,p.b);
        }
    }
    private static Object3D box(float x,float y,float z,float a,float b,float c,float yaw,float r,float g,float l){
        return new Object3D(false,x,y,z,a,b,c,yaw,r,g,l);
    }
    private static Object3D orb(float x,float y,float z,float a,float b,float c,float r,float g,float l){
        return new Object3D(true,x,y,z,a,b,c,0,r,g,l);
    }
    private static Object3D[] pack(java.util.ArrayList<Object3D> pieces){
        return pieces.toArray(new Object3D[0]);
    }
    private static Object3D[] blackHole(){
        java.util.ArrayList<Object3D> p=new java.util.ArrayList<>();
        java.util.Random random=new java.util.Random(0x741C0FE);
        // Keep high-contrast scenery outside the centre where floating menus live.
        for(int i=0;i<25;i++){
            float x=(random.nextFloat()-.5f)*27f,y=(random.nextFloat()-.32f)*14f;
            if(Math.abs(x)<3&&Math.abs(y)<2)x+=x<0?-4:4;
            float s=.025f+random.nextFloat()*.045f;
            float lum=.27f+random.nextFloat()*.4f;
            p.add(box(x,y,-16f-random.nextFloat()*6,s,s,s,0,lum*.74f,lum*.81f,lum));
        }
        float cy=2.50f, cz=-13.5f,cx=3.6f;
        p.add(orb(cx,cy,cz,2.80f,2.80f,2.80f,.002f,.002f,.009f));
        for(int i=0;i<25;i++){
            double a=2*Math.PI*i/25;
            float x=cx+3.18f*(float)Math.cos(a), y=cy+.68f*(float)Math.sin(a)+.21f*(x-cx);
            float z=cz+2.10f*(float)Math.sin(a);
            float hot=.62f+.24f*(float)Math.sin(a-.6);
            p.add(orb(x,y,z,.90f,.22f,.44f,hot,.25f+.27f*hot,.13f+.13f*hot));
        }
        p.add(orb(-7.0f,1.8f,-17.5f,1.26f,1.26f,1.26f,.20f,.29f,.48f));
        return pack(p);
    }
    private static Object3D[] heaven(){
        java.util.ArrayList<Object3D> p=new java.util.ArrayList<>();
        java.util.Random rnd=new java.util.Random(90111);
        for(int i=0;i<10;i++){
            float x=(i-4.5f)*2.4f, z=-7.3f-rnd.nextFloat()*8f;
            float base=-1.4f-rnd.nextFloat()*.45f;
            for(int j=0;j<4;j++){
                float r=1.2f+rnd.nextFloat()*1.20f;
                float lum=.79f+rnd.nextFloat()*.15f;
                p.add(orb(x+(j-1.5f)*.72f,base+rnd.nextFloat()*.39f,z+j*.16f,r*1.70f,r*.66f,r*1.27f,
                    lum,lum,.97f));
            }
        }
        p.add(orb(-6.4f,4.0f,-16f,1.50f,1.50f,.42f,1f,.93f,.69f));
        for(int i=0;i<7;i++){
            float y=-1.25f+i*.17f,z=-7.0f-i*.53f;
            p.add(box(3.6f,y,z,2.3f,.16f,.51f,0,.91f,.91f,.92f));
        }
        p.add(box(3.6f,.04f,-11.1f,3.65f,.25f,1.28f,0,.91f,.90f,.90f));
        for(int side:new int[]{-1,1}){
            float x=3.6f+side*1.16f;
            p.add(box(x,1.19f,-11.08f,.21f,2.45f,.30f,0,.95f,.87f,.64f));
        }
        for(int i=0;i<9;i++){
            double a=Math.PI*i/8;
            p.add(orb(3.6f+1.16f*(float)Math.cos(a),2.38f+.89f*(float)Math.sin(a),-11.08f,
                .30f,.29f,.37f,.97f,.88f,.67f));
        }
        return pack(p);
    }
    private static Object3D[] gallery(){
        java.util.ArrayList<Object3D> p=new java.util.ArrayList<>();
        p.add(box(0,-1.74f,-12.0f,21f,.24f,15f,0,.77f,.80f,.83f));
        p.add(box(0,1.10f,-18.4f,21f,6f,.30f,0,.89f,.91f,.92f));
        p.add(box(-9.0f,1.10f,-12.0f,.24f,6f,13f,0,.81f,.84f,.86f));
        p.add(box(9.0f,1.10f,-12.0f,.24f,6f,13f,0,.85f,.87f,.88f));
        for(int i=0;i<7;i++){
            float x=(i-3)*2.5f;
            p.add(box(x,1.0f,-17.95f,.17f,5.9f,.46f,0,.73f,.77f,.81f));
            p.add(box(x,3.6f,-12.3f,1.6f,.11f,4.0f,0,.99f,.99f,1f));
        }
        for(int i=0;i<4;i++){
            float span=i==3?1.1f:.75f;
            float x=i%2==0?4.5f:-4.9f,z=-8.0f-i*2.0f;
            p.add(box(x,-1.33f,z,1.9f,.55f,1.9f,0,.95f,.95f,.96f));
            p.add(box(x,-.39f,z,span,1.8f,span,.35f+i*.45f,.72f,.018f,.037f));
            p.add(box(x+.10f,.73f,z-.13f,span*.88f,.52f,span*.88f,.80f+i*.6f,.92f,.027f,.055f));
            p.add(box(x-.38f,.07f,z-.03f,span*1.55f,.29f,span*.48f,-.50f+i*.51f,.82f,.020f,.044f));
        }
        p.add(box(4.1f,.32f,-18.10f,.38f,3.35f,.12f,0,.78f,.025f,.049f));
        return pack(p);
    }
}

