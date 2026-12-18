package ru.cardboard.hands;

import java.util.Arrays;

/** Monocular short-baseline translation. A depth prior sets the approximate metric scale. */
final class VisualOdometry6Dof {
    static final int W=80,H=45;
    private static final int R=2, SEARCH=5;
    private static final float DEPTH=1.75f, CX=(W-1)*.5f, CY=(H-1)*.5f;
    private final byte[] key=new byte[W*H];
    private final short[] warped=new short[W*H];
    private final float[] pose=new float[16], rel=new float[9];
    private final float[] u=new float[24], v=new float[24], px=new float[24], py=new float[24];
    private final float[] temp=new float[24], ratios=new float[24];
    private final int[] costs=new int[(2*SEARCH+1)*(2*SEARCH+1)];
    private long keyTime;
    private int age;
    private float keyHandX,keyHandY,keyHandRadius;
    private boolean keyMasked;

    void reset(){keyTime=0;age=0;}

    /** headToWorld is column-major in landscape screen axes (+X right, +Y up, -Z forward). */
    int update(byte[] current,float fx,float fy,float[] headToWorld,long time,
               float handX,float handY,float handRadius,float[] worldDelta){
        Arrays.fill(worldDelta,0f);
        if(!(fx>0&&fy>0)||time<=0)return 0;
        boolean mask=Float.isFinite(handX)&&Float.isFinite(handY)&&handRadius>0;
        if(keyTime==0||time<=keyTime||time-keyTime>850_000_000L){
            remember(current,headToWorld,time,mask,handX,handY,handRadius);
            return 0;
        }
        // Coordinates in the previous camera projected into the new camera, cancelling gyro rotation.
        for(int row=0;row<3;row++)for(int col=0;col<3;col++)
            rel[row*3+col]=headToWorld[row*4]*pose[col*4]+headToWorld[row*4+1]*pose[col*4+1]
                +headToWorld[row*4+2]*pose[col*4+2];
        if(rel[0]+rel[4]+rel[8]<2.94f){
            remember(current,headToWorld,time,mask,handX,handY,handRadius);
            return 0;
        }
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            float a=(x-CX)/fx,b=(CY-y)/fy;
            float z=-(rel[6]*a+rel[7]*b-rel[8]);
            float tx=CX+fx*(rel[0]*a+rel[1]*b-rel[2])/z;
            float ty=CY-fy*(rel[3]*a+rel[4]*b-rel[5])/z;
            int i=y*W+x;
            if(!(z>0&&tx>=0&&ty>=0&&tx<W-1&&ty<H-1)
                    ||(mask&&insideMask(tx,ty,handX,handY,handRadius))){warped[i]=-1;continue;}
            int ix=(int)tx,iy=(int)ty,p=iy*W+ix;
            float dx=tx-ix,dy=ty-iy;
            float top=(current[p]&255)*(1-dx)+(current[p+1]&255)*dx;
            float bottom=(current[p+W]&255)*(1-dx)+(current[p+W+1]&255)*dx;
            warped[i]=(short)Math.round(top*(1-dy)+bottom*dy);
        }
        int n=0;
        for(int j=0;j<4;j++)for(int i=0;i<6;i++){
            int x=11+i*11,y=8+j*9;
            if(keyMasked&&insideMask(x,y,keyHandX,keyHandY,keyHandRadius+.06f))continue;
            int lo=255,hi=0;
            for(int dy=-R;dy<=R;dy++)for(int dx=-R;dx<=R;dx++){
                int q=key[(y+dy)*W+x+dx]&255;
                lo=Math.min(lo,q);hi=Math.max(hi,q);
            }
            if(hi-lo<15)continue;
            int best=10_000,bx=0,by=0,k=0;
            for(int dy=-SEARCH;dy<=SEARCH;dy++)for(int dx=-SEARCH;dx<=SEARCH;dx++){
                int cost=sad(x,y,dx,dy);
                costs[k++]=cost;
                if(cost<best){best=cost;bx=dx;by=dy;}
            }
            if(best>700||Math.abs(bx)==SEARCH||Math.abs(by)==SEARCH)continue;
            int other=10_000;k=0;
            for(int dy=-SEARCH;dy<=SEARCH;dy++)for(int dx=-SEARCH;dx<=SEARCH;dx++){
                int ox=dx-bx,oy=dy-by;
                if(ox*ox+oy*oy>=4)other=Math.min(other,costs[k]);
                k++;
            }
            if(other-best<24)continue;
            int stride=2*SEARCH+1,index=(by+SEARCH)*stride+bx+SEARCH;
            u[n]=bx+subpixel(costs[index-1],best,costs[index+1]);
            v[n]=by+subpixel(costs[index-stride],best,costs[index+stride]);
            px[n]=x-CX;py[n]=y-CY;n++;
        }
        if(n<5){
            remember(current,headToWorld,time,mask,handX,handY,handRadius);
            return 0;
        }
        float medU=median(u,n),medV=median(v,n);
        int m=0;
        for(int i=0;i<n;i++){
            float r2=px[i]*px[i]+py[i]*py[i];
            if(r2>=100)ratios[m++]=((u[i]-medU)*px[i]+(v[i]-medV)*py[i])/r2;
        }
        float zoom=m>=5?median(ratios,m):0f;
        int inliers=0;
        for(int i=0;i<n;i++)
            if(Math.abs(u[i]-medU-zoom*px[i])<=1.1f&&Math.abs(v[i]-medV-zoom*py[i])<=1.1f)inliers++;
        if(inliers<5||inliers*5<3*n){
            remember(current,headToWorld,time,mask,handX,handY,handRadius);
            return 0;
        }
        float dx=-medU*DEPTH/fx,dy=medV*DEPTH/fy,dz=-zoom*DEPTH;
        if(Math.abs(medU)<.30f&&Math.abs(medV)<.30f&&Math.abs(dz)<.005f){
            if(++age>=12)remember(current,headToWorld,time,mask,handX,handY,handRadius);
            return inliers;
        }
        dx=clamp(dx,.14f);dy=clamp(dy,.14f);dz=clamp(dz,.13f);
        for(int row=0;row<3;row++)worldDelta[row]=pose[row]*dx+pose[row+4]*dy+pose[row+8]*dz;
        remember(current,headToWorld,time,mask,handX,handY,handRadius);
        return inliers;
    }

    private int sad(int x,int y,int dx,int dy){
        int sum=0;
        for(int row=-R;row<=R;row++){
            int a=(y+row)*W+x-R,b=a+dy*W+dx;
            for(int i=0;i<=2*R;i++){
                int sample=warped[b+i];
                if(sample<0)return 10_000;
                sum+=Math.abs((key[a+i]&255)-sample);
            }
        }
        return sum;
    }

    private static boolean insideMask(float x,float y,float mx,float my,float radius){
        float dx=(x+.5f)/W-mx,dy=(y+.5f)/H-my;
        return dx*dx+dy*dy<radius*radius;
    }

    private float median(float[] values,int n){
        System.arraycopy(values,0,temp,0,n);
        Arrays.sort(temp,0,n);
        return (temp[n/2]+temp[(n-1)/2])*.5f;
    }
    private static float clamp(float x,float max){return Math.max(-max,Math.min(max,x));}
    private static float subpixel(int left,int center,int right){
        if(left>=10_000||right>=10_000)return 0;
        int curvature=left+right-2*center;
        return curvature>0?clamp(.5f*(left-right)/curvature,.5f):0f;
    }

    private void remember(byte[] frame,float[] rotation,long time,boolean masked,float x,float y,float r){
        System.arraycopy(frame,0,key,0,key.length);
        System.arraycopy(rotation,0,pose,0,16);
        keyTime=time;age=0;keyMasked=masked;keyHandX=x;keyHandY=y;keyHandRadius=r;
    }
}
