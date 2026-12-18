package ru.cardboard.hands;

import java.nio.FloatBuffer;

/** A shallow, shaded solid palm and tapered articulated fingers. One reused mesh. */
final class HandMesh {
    static final int SIDES=7, MAX_VERTICES=16*SIDES*12;
    private static final float[] COS=new float[SIDES], SIN=new float[SIDES];
    static { for(int i=0;i<SIDES;i++){double a=i*(Math.PI*2/SIDES);COS[i]=(float)Math.cos(a);SIN[i]=(float)Math.sin(a);} }
    private final float[] a=new float[SIDES*6], b=new float[SIDES*6];
    private static final int[] FINGERS={1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20};
    private static final float[] RADII={.010f,.0088f,.0078f,.0059f,.0092f,.0083f,.0072f,.0058f,
        .0097f,.0087f,.0076f,.006f,.0088f,.0077f,.0068f,.0054f,.0077f,.0066f,.0057f,.0046f};

    static float palm(float[] xyz,int c) {
        return (2*xyz[c]+xyz[15+c]+xyz[27+c]+xyz[39+c]+xyz[51+c])/6f;
    }
    int fill(FloatBuffer out,float[] h){
        out.clear();
        float wx=h[0],wy=h[1],wz=h[2];
        float mx=(h[15]+h[27]+h[39]+h[51])*.25f,my=(h[16]+h[28]+h[40]+h[52])*.25f,mz=(h[17]+h[29]+h[41]+h[53])*.25f;
        float hx=h[51]-h[15],hy=h[52]-h[16],hz=h[53]-h[17], breadth=len(hx,hy,hz);
        float palmWidth=Math.max(.021f,Math.min(.057f,breadth*.62f));
        tube(out,wx,wy,wz,mx,my,mz,palmWidth*.62f,palmWidth,.39f,hx,hy,hz);
        for(int f=0;f<5;f++)for(int i=1;i<4;i++){
            int j=f*4+i, k=FINGERS[j-1]*3, l=FINGERS[j]*3;
            float r=RADII[j-1], s=RADII[j];
            tube(out,h[k],h[k+1],h[k+2],h[l],h[l+1],h[l+2],r,s,.89f,hx,hy,hz);
        }
        int vertices=out.position()/6;out.flip();return vertices;
    }
    private void tube(FloatBuffer out,float x,float y,float z,float X,float Y,float Z,float ra,float rb,float thin,
                      float ux,float uy,float uz){
        float dx=X-x,dy=Y-y,dz=Z-z,L=len(dx,dy,dz);
        if(!Float.isFinite(L)||L<.00015f)return;
        dx/=L;dy/=L;dz/=L;
        float dot=dx*ux+dy*uy+dz*uz;
        ux-=dx*dot;uy-=dy*dot;uz-=dz*dot;
        float q=len(ux,uy,uz);
        if(q<.0002f){
            if(Math.abs(dx)<.8f){ux=1-dx*dx;uy=-dx*dy;uz=-dx*dz;}
            else{ux=-dy*dx;uy=1-dy*dy;uz=-dy*dz;}
            q=len(ux,uy,uz);
        }
        ux/=q;uy/=q;uz/=q;
        float vx=dy*uz-dz*uy,vy=dz*ux-dx*uz,vz=dx*uy-dy*ux;
        float ea=Math.min(ra*.46f,L*.26f), eb=Math.min(rb*.64f,L*.35f);
        x-=dx*ea;y-=dy*ea;z-=dz*ea;X+=dx*eb;Y+=dy*eb;Z+=dz*eb;
        for(int n=0;n<SIDES;n++){
            float c=COS[n],s=SIN[n],nx=ux*c+vx*s/thin,ny=uy*c+vy*s/thin,nz=uz*c+vz*s/thin;
            float f=len(nx,ny,nz);nx/=f;ny/=f;nz/=f;
            float px=ux*c+vx*s*thin,py=uy*c+vy*s*thin,pz=uz*c+vz*s*thin;
            ring(a,n,x+px*ra,y+py*ra,z+pz*ra,nx,ny,nz);
            ring(b,n,X+px*rb,Y+py*rb,Z+pz*rb,nx,ny,nz);
        }
        for(int i=0;i<SIDES;i++){
            int j=(i+1)%SIDES;
            vert(out,a,i);vert(out,a,j);vert(out,b,j);vert(out,a,i);vert(out,b,j);vert(out,b,i);
            point(out,x,y,z,-dx,-dy,-dz); cap(out,a,j,-dx,-dy,-dz);cap(out,a,i,-dx,-dy,-dz);
            point(out,X,Y,Z,dx,dy,dz);cap(out,b,i,dx,dy,dz);cap(out,b,j,dx,dy,dz);
        }
    }
    private static float len(float x,float y,float z){return (float)Math.sqrt(x*x+y*y+z*z);}
    private static void ring(float[] r,int i,float x,float y,float z,float nx,float ny,float nz){
        i*=6;r[i]=x;r[i+1]=y;r[i+2]=z;r[i+3]=nx;r[i+4]=ny;r[i+5]=nz;
    }
    private static void vert(FloatBuffer out,float[] r,int i){out.put(r,i*6,6);}
    private static void cap(FloatBuffer out,float[] r,int i,float nx,float ny,float nz){i*=6;point(out,r[i],r[i+1],r[i+2],nx,ny,nz);}
    private static void point(FloatBuffer out,float x,float y,float z,float nx,float ny,float nz){out.put(x).put(y).put(z).put(nx).put(ny).put(nz);}
}
