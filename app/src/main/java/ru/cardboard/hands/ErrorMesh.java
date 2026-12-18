package ru.cardboard.hands;

import java.util.Arrays;

/** Centered extruded bitmap lettering, interleaved position and normal (six floats). */
final class ErrorMesh {
    private static final String[] E = {"#####","##...","##...","####.","##...","##...","#####"};
    private static final String[] R = {"####.","##.##","##.##","####.","####.","##.##","##.##"};
    private static final String[] O = {".###.","##.##","##.##","##.##","##.##","##.##",".###."};
    private static final String[][] GLYPHS = {E,R,R,O,R};
    private static final int ROWS=7,COLS=29;
    private static final float Z=.065f;
    private ErrorMesh() {}
    private static boolean ink(int row,int col) {
        return row>=0&&row<ROWS&&col>=0&&col<COLS&&col%6<5&&GLYPHS[col/6][row].charAt(col%6)=='#';
    }
    static float[] vertices() {
        Buffer b=new Buffer();
        for(int row=0;row<ROWS;row++) for(int col=0;col<COLS;col++) {
            if(!ink(row,col)) continue;
            float l=col/(float)COLS-.5f, r=(col+1)/(float)COLS-.5f;
            float t=.15f-row*.30f/ROWS, d=.15f-(row+1)*.30f/ROWS;
            b.quad(l,d,Z,r,d,Z,r,t,Z,l,t,Z,0,0,1);
            b.quad(r,d,-Z,l,d,-Z,l,t,-Z,r,t,-Z,0,0,-1);
            if(!ink(row,col-1)) b.quad(l,d,-Z,l,d,Z,l,t,Z,l,t,-Z,-1,0,0);
            if(!ink(row,col+1)) b.quad(r,d,Z,r,d,-Z,r,t,-Z,r,t,Z,1,0,0);
            if(!ink(row-1,col)) b.quad(l,t,Z,r,t,Z,r,t,-Z,l,t,-Z,0,1,0);
            if(!ink(row+1,col)) b.quad(l,d,-Z,r,d,-Z,r,d,Z,l,d,Z,0,-1,0);
        }
        return Arrays.copyOf(b.values,b.count);
    }
    private static final class Buffer {
        private float[] values=new float[4096];
        private int count;
        private void vertex(float x,float y,float z,float nx,float ny,float nz) {
            if(count+6>values.length) values=Arrays.copyOf(values,values.length*2);
            values[count++]=x; values[count++]=y; values[count++]=z;
            values[count++]=nx; values[count++]=ny; values[count++]=nz;
        }
        private void quad(float ax,float ay,float az,float bx,float by,float bz,float cx,float cy,float cz,
                          float dx,float dy,float dz,float nx,float ny,float nz) {
            vertex(ax,ay,az,nx,ny,nz); vertex(bx,by,bz,nx,ny,nz); vertex(cx,cy,cz,nx,ny,nz);
            vertex(ax,ay,az,nx,ny,nz); vertex(cx,cy,cz,nx,ny,nz); vertex(dx,dy,dz,nx,ny,nz);
        }
    }
}
