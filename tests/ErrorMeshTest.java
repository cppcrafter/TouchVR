package ru.cardboard.hands;
final class ErrorMeshTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static boolean near(float a,float b){return Math.abs(a-b)<1e-5f;}
    public static void main(String[] args){
        float[] v=ErrorMesh.vertices();
        float[] low={10,10,10}, high={-10,-10,-10};
        boolean[][] front=new boolean[7][29];
        check(v.length>0&&v.length%18==0);
        for(int i=0;i<v.length;i+=18){
            float ax=v[i+6]-v[i],ay=v[i+7]-v[i+1],az=v[i+8]-v[i+2];
            float bx=v[i+12]-v[i],by=v[i+13]-v[i+1],bz=v[i+14]-v[i+2];
            float x=v[i+3],y=v[i+4],z=v[i+5];
            check(near(x*x+y*y+z*z,1));
            check((ay*bz-az*by)*x+(az*bx-ax*bz)*y+(ax*by-ay*bx)*z>0);
            for(int j=i;j<i+18;j+=6)for(int k=0;k<3;k++){
                check(Float.isFinite(v[j+k])&&near(v[j+k+3],v[i+k+3]));
                low[k]=Math.min(low[k],v[j+k]);high[k]=Math.max(high[k],v[j+k]);
            }
            if(z==1){
                float cx=(v[i]+v[i+6]+v[i+12])/3,cy=(v[i+1]+v[i+7]+v[i+13])/3;
                front[(int)((.15f-cy)/.30f*7)][(int)((cx+.5f)*29)]=true;
            }
        }
        float[] limits={.5f,.15f,.065f};
        for(int i=0;i<3;i++)check(near(low[i],-limits[i])&&near(high[i],limits[i]));
        for(int c=5;c<29;c+=6)for(int r=0;r<7;r++)check(!front[r][c]);
        for(int i=0;i<5;i++){
            int reaches=0;boolean[][] glyph=new boolean[7][5];
            for(int r=0;r<7;r++)for(int c=0;c<5;c++)
                if(front[r][i*6+c]){glyph[r][c]=true;reaches++;}
            int c=0;while(c<5&&!glyph[0][c])c++;
            check(c<5&&reaches>=18&&flood(glyph,0,c)==reaches);
        }
        System.out.println("PASS ErrorMesh bounds, winding, unit normals and connected glyphs ("+v.length/18+" triangles)");
    }
    static int flood(boolean[][] a,int r,int c){
        if(r<0||r>=7||c<0||c>=5||!a[r][c])return 0;
        a[r][c]=false;
        return 1+flood(a,r+1,c)+flood(a,r-1,c)+flood(a,r,c+1)+flood(a,r,c-1);
    }
}
