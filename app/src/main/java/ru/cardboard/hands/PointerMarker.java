package ru.cardboard.hands;

/** Detects only the original 60 mm printed pointer marker. One instance per camera worker. */
final class PointerMarker {
    static final float SIDE_METERS=.06f;
    // The border is all black. The inner 6x6 payload is deliberately asymmetric.
    static final String[] CODE={"001010","100010","100111","010111","101001","111011"};
    private static final long BUILTIN = builtinBits();
    private final int[] cellCenters = new int[64], borderCenters = new int[28];

    private static long builtinBits() {
        long bits=0;
        for(int y=0;y<6;y++)for(int x=0;x<6;x++)
            if(CODE[y].charAt(x)=='1')bits|=1L<<(y*6+x);
        return bits;
    }
    static final class Sample {
        final float x,y,z;
        Sample(float x,float y,float z){this.x=x;this.y=y;this.z=z;}
    }
    private int[] seen=new int[0],queue=new int[0], rowMin=new int[0],rowMax=new int[0], points=new int[0],hull=new int[0];
    private final int[] hist=new int[256],corner=new int[4];
    private final double[] square=new double[8],ordered=new double[8],h=new double[8],fit=new double[8];
    private final double[] equations=new double[72], edgeLines=new double[12];
    private int stamp;

    Sample detect(byte[] luma,int width,int height,float fx,float fy,float cx,float cy) {
        long total=(long)width*height;
        if(luma==null||width<30||height<30||total>1_000_000||total>luma.length||
            !(fx>0&&fy>0)||!Float.isFinite(fx)||!Float.isFinite(fy)||!Float.isFinite(cx)||!Float.isFinite(cy))return null;
        int size=(int)total;
        if(seen.length<size){seen=new int[size];queue=new int[size];}
        if(rowMin.length<height){rowMin=new int[height];rowMax=new int[height];points=new int[height*2];hull=new int[height*4];}
        if(++stamp==Integer.MAX_VALUE){java.util.Arrays.fill(seen,0);stamp=1;}
        int threshold=threshold(luma,size);
        if(threshold<0)return null;
        Sample best=null;
        double bestArea=0;
        for(int i=0;i<size;i++){
            if(seen[i]==stamp||(luma[i]&255)>threshold)continue;
            queue[0]=i;seen[i]=stamp;
            int first=0,last=1;
            int x0=width,y0=height,x1=0,y1=0;
            while(first<last){
                int p=queue[first++],x=p%width,y=p/width;
                x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);
                if(x>0)last=add(luma,p-1,threshold,last);
                if(x+1<width)last=add(luma,p+1,threshold,last);
                if(y>0)last=add(luma,p-width,threshold,last);
                if(y+1<height)last=add(luma,p+width,threshold,last);
            }
            if(last<400||last>size*.72||x0<2||y0<2||x1>=width-2||y1>=height-2)continue;
            if(!extractCorners(width,y0,y1,last))continue;
            double area=0,minEdge=Double.POSITIVE_INFINITY,maxEdge=0;
            for(int j=0;j<4;j++){square[2*j]=corner[j]%width+.5;square[2*j+1]=corner[j]/width+.5;}
            for(int j=0;j<4;j++){
                int k=(j+1)%4;
                double x=square[2*j],y=square[2*j+1],u=square[2*k],v=square[2*k+1];
                double edge=Math.hypot(x-u,y-v);
                minEdge=Math.min(minEdge,edge);maxEdge=Math.max(maxEdge,edge);
                area+=x*v-y*u;
            }
            area*=.5;
            if(minEdge<24||maxEdge>minEdge*2.8||area<520||area<=bestArea||last<area*.38||last>area*1.2)continue;
            for(int j=0;j<4;j++){
                int k=(j+1)%4,l=(j+2)%4;
                if((square[2*k]-square[2*j])*(square[2*l+1]-square[2*k+1])-
                   (square[2*k+1]-square[2*j+1])*(square[2*l]-square[2*k])<30){area=0;break;}
            }
            if(area<=bestArea)continue;
            refineEdges(luma,width,threshold,last);
            if(!solve(square,h))continue;
            long bits=readPayload(luma,width,height);
            if(bits<0)continue;
            int turn=match(bits);
            if(turn<0)continue;
            for(int j=0;j<4;j++){int k=(j+turn)%4;ordered[2*j]=square[2*k];ordered[2*j+1]=square[2*k+1];}
            if(!solve(ordered,fit))continue;
            Sample s=pose(fit,fx,fy,cx,cy);
            if(s!=null){best=s;bestArea=area;}
        }
        return best;
    }
    private boolean extractCorners(int width,int y0,int y1,int size){
        java.util.Arrays.fill(rowMin,y0,y1+1,width);
        java.util.Arrays.fill(rowMax,y0,y1+1,-1);
        for(int i=0;i<size;i++){
            int p=queue[i],y=p/width,x=p%width;
            if(x<rowMin[y])rowMin[y]=x;
            if(x>rowMax[y])rowMax[y]=x;
        }
        int n=0;
        for(int y=y0;y<=y1;y++)if(rowMax[y]>=0){
            points[n++]=y*width+rowMin[y];
            if(rowMax[y]!=rowMin[y])points[n++]=y*width+rowMax[y];
        }
        int count=0;
        for(int i=0;i<n;i++){
            while(count>=2&&cross(hull[count-2],hull[count-1],points[i],width)<=0)count--;
            hull[count++]=points[i];
        }
        int split=count+1;
        for(int i=n-2;i>=0;i--){
            while(count>=split&&cross(hull[count-2],hull[count-1],points[i],width)<=0)count--;
            hull[count++]=points[i];
        }
        if(--count<4)return false;
        // For each diagonal, the largest quadrilateral is the largest triangle on
        // each side of that diagonal. This avoids deleting a real corner greedily.
        int best=-1;
        for(int a=0;a<count-3;a++)for(int c=a+2;c<count-1;c++){
            int b=a+1,d=c+1,p=-1,q=-1;
            for(int i=a+1;i<c;i++){
                int area=cross(hull[a],hull[i],hull[c],width);
                if(area>p){p=area;b=i;}
            }
            for(int i=c+1;i<count;i++){
                int area=cross(hull[a],hull[c],hull[i],width);
                if(area>q){q=area;d=i;}
            }
            if(p+q>best){
                best=p+q;corner[0]=hull[a];corner[1]=hull[b];corner[2]=hull[c];corner[3]=hull[d];
            }
        }
        return true;
    }
    private void refineEdges(byte[] pixels,int width,int threshold,int count){
        for(int i=0;i<4;i++){
            int j=(i+1)%4;
            double x0=square[2*i],y0=square[2*i+1],dx=square[2*j]-x0,dy=square[2*j+1]-y0;
            double length=Math.hypot(dx,dy);dx/=length;dy/=length;
            // Inward normal, since hull visits clockwise in image coordinates.
            double nx=-dy,ny=dx,tSum=0,nSum=0,tt=0,tn=0,num=0;
            for(int q=0;q<count;q++){
                int p=queue[q];
                if((pixels[p-1]&255)<=threshold&&(pixels[p+1]&255)<=threshold&&
                   (pixels[p-width]&255)<=threshold&&(pixels[p+width]&255)<=threshold)continue;
                double x=p%width+.5-x0,y=p/width+.5-y0;
                double along=x*dx+y*dy,off=x*nx+y*ny;
                if(along<.11*length||along>.89*length||Math.abs(off)>4.8)continue;
                tSum+=along;nSum+=off;tt+=along*along;tn+=along*off;num++;
            }
            double var=num*tt-tSum*tSum;
            if(num<7||var<1e-6)return;
            double slope=(num*tn-tSum*nSum)/var,intercept=(nSum-slope*tSum)/num-.38;
            edgeLines[3*i]=nx-slope*dx;edgeLines[3*i+1]=ny-slope*dy;
            edgeLines[3*i+2]=intercept+x0*edgeLines[3*i]+y0*edgeLines[3*i+1];
        }
        for(int i=0;i<4;i++){
            int a=((i+3)%4)*3,b=i*3;
            double d=edgeLines[a]*edgeLines[b+1]-edgeLines[b]*edgeLines[a+1];
            if(Math.abs(d)<.25)return;
            double x=(edgeLines[a+2]*edgeLines[b+1]-edgeLines[b+2]*edgeLines[a+1])/d;
            double y=(edgeLines[a]*edgeLines[b+2]-edgeLines[b]*edgeLines[a+2])/d;
            if(Math.hypot(x-square[2*i],y-square[2*i+1])>7)return;
            ordered[2*i]=x;ordered[2*i+1]=y;
        }
        System.arraycopy(ordered,0,square,0,8);
    }
    private static int cross(int a,int b,int c,int w){
        return (b%w-a%w)*(c/w-a/w)-(b/w-a/w)*(c%w-a%w);
    }
    private int add(byte[] luma,int pixel,int max,int tail){
        if(seen[pixel]!=stamp&&(luma[pixel]&255)<=max){seen[pixel]=stamp;queue[tail++]=pixel;}
        return tail;
    }
    private int threshold(byte[] y,int size){
        java.util.Arrays.fill(hist,0);
        int count=0,total=0;
        for(int i=0;i<size;i+=4){int v=y[i]&255;hist[v]++;count++;total+=v;}
        double top=0;int n0=0,s0=0,result=-1;
        for(int v=0;v<256;v++){
            n0+=hist[v];s0+=v*hist[v];int n1=count-n0;
            if(n0==0)continue;if(n1==0)break;
            double a=s0/(double)n0,b=(total-s0)/(double)n1,d=b-a;
            if(d<25)continue;
            double score=d*d*n0*n1;
            if(score>top){top=score;result=(int)((a+b)*.5);}
        }
        return result;
    }
    private int lumaAt(byte[] luma,int w,int ht,double u,double v){
        double z=h[6]*u+h[7]*v+1;
        int x=(int)Math.floor((h[0]*u+h[1]*v+h[2])/z);
        int y=(int)Math.floor((h[3]*u+h[4]*v+h[5])/z);
        return z>.01&&x>=0&&y>=0&&x<w&&y<ht?luma[y*w+x]&255:-1;
    }
    private long readPayload(byte[] luma,int w,int ht){
        int j=0;
        for(int y=0;y<8;y++)for(int x=0;x<8;x++){
            int value=lumaAt(luma,w,ht,(x+.5)/8,(y+.5)/8);
            if(value<0)return -1;
            cellCenters[y*8+x]=value;
            if(x==0||x==7||y==0||y==7)borderCenters[j++]=value;
        }
        java.util.Arrays.sort(cellCenters);
        java.util.Arrays.sort(borderCenters);
        int dark=borderCenters[14], bright=cellCenters[59];
        if(bright-dark<26)return -1;
        int threshold=(dark+bright)/2;
        int border=0; long bits=0;
        for(int y=0;y<8;y++)for(int x=0;x<8;x++){
            double u=(x+.5)/8,v=(y+.5)/8;
            int center=lumaAt(luma,w,ht,u,v),a=lumaAt(luma,w,ht,u-.03,v-.03),
                b=lumaAt(luma,w,ht,u+.03,v-.03),c=lumaAt(luma,w,ht,u-.03,v+.03),
                d=lumaAt(luma,w,ht,u+.03,v+.03);
            if(Math.min(center,Math.min(Math.min(a,b),Math.min(c,d)))<0)return -1;
            int votes=(center<=threshold?1:0)+(a<=threshold?1:0)+(b<=threshold?1:0)+(c<=threshold?1:0)+(d<=threshold?1:0);
            if(x==0||x==7||y==0||y==7){if(votes>=4)border++;}
            else if(votes>=3)bits|=1L<<((y-1)*6+x-1);
        }
        if(border<27)return -1;
        int quiet=0,valid=0;
        for(int i=0;i<5;i++){
            double p=(i+.5)/5;
            for(int side=0;side<4;side++){
                int q=side==0?lumaAt(luma,w,ht,p,-.055):side==1?lumaAt(luma,w,ht,1.055,p):
                    side==2?lumaAt(luma,w,ht,p,1.055):lumaAt(luma,w,ht,-.055,p);
                if(q>=0){valid++;if(q>threshold)quiet++;}
            }
        }
        if(valid<12||quiet*5<valid*4)return -1;
        return bits;
    }

    private int match(long bits) {
        int match=-1,lowest=37,next=37;
        for(int r=0;r<4;r++){
            int errors=0;
            for(int y=0;y<6;y++)for(int x=0;x<6;x++){
                int sx=r==1?5-y:r==2?5-x:r==3?y:x;
                int sy=r==1?x:r==2?5-y:r==3?5-x:y;
                if(((bits>>>(sy*6+sx))&1)!=((BUILTIN>>>(y*6+x))&1))errors++;
            }
            if(errors<lowest){next=lowest;lowest=errors;match=r;}else next=Math.min(next,errors);
        }
        return lowest<=2&&next-lowest>=3?match:-1;
    }

    private boolean solve(double[] corners,double[] out){
        java.util.Arrays.fill(equations,0);
        for(int i=0;i<4;i++){
            int a=18*i,b=a+9;
            double u=i==0||i==3?0:1,v=i<2?0:1,x=corners[2*i],y=corners[2*i+1];
            equations[a]=u;equations[a+1]=v;equations[a+2]=1;equations[a+6]=-u*x;equations[a+7]=-v*x;equations[a+8]=x;
            equations[b+3]=u;equations[b+4]=v;equations[b+5]=1;equations[b+6]=-u*y;equations[b+7]=-v*y;equations[b+8]=y;
        }
        for(int x=0;x<8;x++){
            int p=x;
            for(int y=x+1;y<8;y++)if(Math.abs(equations[y*9+x])>Math.abs(equations[p*9+x]))p=y;
            if(Math.abs(equations[p*9+x])<1e-8)return false;
            for(int j=x;j<9;j++){
                double t=equations[x*9+j];equations[x*9+j]=equations[p*9+j];equations[p*9+j]=t;
            }
            double scale=equations[x*9+x];
            for(int j=x;j<9;j++)equations[x*9+j]/=scale;
            for(int y=0;y<8;y++)if(y!=x){
                double f=equations[y*9+x];
                for(int j=x;j<9;j++)equations[y*9+j]-=f*equations[x*9+j];
            }
        }
        for(int i=0;i<8;i++)out[i]=equations[9*i+8];
        return true;
    }
    private Sample pose(double[] m,float fx,float fy,float cx,float cy){
        double ax=(m[0]-cx*m[6])/fx,ay=(m[3]-cy*m[6])/fy,az=m[6];
        double bx=(m[1]-cx*m[7])/fx,by=(m[4]-cy*m[7])/fy,bz=m[7];
        double an=Math.sqrt(ax*ax+ay*ay+az*az),bn=Math.sqrt(bx*bx+by*by+bz*bz);
        if(!(an>1e-5&&bn>1e-5)||an>bn*1.36||bn>an*1.36)return null;
        double scale=SIDE_METERS/(.5*(an+bn));
        ax/=an;ay/=an;az/=an;
        double dot=ax*bx+ay*by+az*bz;
        if(Math.abs(dot/bn)>.29)return null;
        bx-=dot*ax;by-=dot*ay;bz-=dot*az;
        double n=Math.sqrt(bx*bx+by*by+bz*bz);
        bx/=n;by/=n;bz/=n;
        double zx=ay*bz-az*by,zy=az*bx-ax*bz,zz=ax*by-ay*bx;
        if(zz<.28)return null;
        // The projective centre in camera coordinates, without the old head-pose inversion.
        double d=1+(m[6]+m[7])*.5;
        double x=((m[0]+m[1])*.5+m[2]-cx*d)*scale/fx;
        double y=((m[3]+m[4])*.5+m[5]-cy*d)*scale/fy;
        double z=scale*d;
        if(!(z>.055&&z<2&&Math.abs(x)<2&&Math.abs(y)<2))return null;
        return new Sample((float)x,(float)-y,(float)-z);
    }
}
