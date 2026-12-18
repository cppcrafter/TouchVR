package ru.cardboard.hands;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class PointerMarkerTest {
    private static final int W=320,H=240;
    static byte[] render(BufferedImage im,double degrees,double tilt,double cx,double cy,boolean wrong) {
        double fc=270, z=.24, ar=Math.toRadians(degrees), t=Math.toRadians(tilt);
        double c=Math.cos(ar),s=Math.sin(ar),ct=Math.cos(t),st=Math.sin(t);
        byte[] data=new byte[W*H];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            double dx=(x+.5-cx)/fc,dy=(y+.5-cy)/fc;
            double xr=c*dx+s*dy,yr=-s*dx+c*dy;
            double mx=xr*z/(ct-st*xr),my=yr*(z+st*mx);
            int ix=(int)Math.floor(31+(mx/.06+.5)*388),iy=(int)Math.floor(31+(my/.06+.5)*388);
            int rgb=ix<0||ix>=im.getWidth()||iy<0||iy>=im.getHeight()?255:im.getRGB(ix,iy)&255;
            if(wrong&&mx>-.022&&mx<.022&&my>-.022&&my<.022)rgb=255;
            data[y*W+x]=(byte)(22+rgb*210/255);
        }
        return data;
    }
    static void check(boolean value,String what){if(!value)throw new AssertionError(what);}
    public static void main(String[] a)throws Exception{
        BufferedImage jpg=ImageIO.read(new File(a.length == 0 ? "tests/fixtures/pointer-marker-reference.jpg" : a[0]));
        PointerMarker d=new PointerMarker();
        int n=0;
        for(int r:new int[]{0,33,90,150,180,233,270,320})
            for(int t:new int[]{0,-25,28}){
                PointerMarker.Sample p=d.detect(render(jpg,r,t,181,105,false),W,H,270,270,160,120);
                check(p!=null,"detect "+r+" "+t);
                check(Math.abs(p.z+.24)<.025&&p.x>0&&p.y>0,"depth and axes "+r+" "+t);
                n++;
            }
        check(d.detect(render(jpg,18,20,160,120,true),W,H,270,270,160,120)==null,"wrong payload rejected");
        check(d.detect(new byte[W*H],W,H,270,270,160,120)==null,"blank rejected");
        BufferedImage custom=new BufferedImage(jpg.getWidth(),jpg.getHeight(),BufferedImage.TYPE_BYTE_GRAY);
        String[] code={"010011","011000","100110","001101","110010","011100"};
        for(int y=0;y<custom.getHeight();y++)for(int x=0;x<custom.getWidth();x++){
            int cellx=(x-31)*8/388,celly=(y-31)*8/388;
            boolean outside=x<31||y<31||x>=419||y>=419;
            boolean black=!outside&&(cellx==0||cellx==7||celly==0||celly==7||
                code[celly-1].charAt(cellx-1)=='1');
            custom.setRGB(x,y,black?0xff000000:0xffffffff);
        }
        byte[] c=render(custom,18,32,179,111,false);
        check(d.detect(c,W,H,270,270,160,120)==null,"reject a different bordered 8x8 marker");
        byte[] src=render(jpg,33,40,170,110,false), dimBlur=new byte[src.length];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int sum=0,k=0;
            for(int yy=Math.max(0,y-1);yy<=Math.min(H-1,y+1);yy++)
                for(int xx=Math.max(0,x-1);xx<=Math.min(W-1,x+1);xx++){sum+=src[yy*W+xx]&255;k++;}
            dimBlur[y*W+x]=(byte)(16+sum/k/5);
        }
        check(d.detect(dimBlur,W,H,270,270,160,120)!=null,"detect combined dim/blur/skew");
        System.out.println((n+4)+" exact-marker, negative, dim/blur, perspective and depth checks passed");
    }
}
