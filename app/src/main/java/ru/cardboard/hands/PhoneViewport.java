package ru.cardboard.hands;

/** Center a 16:9 image in the landscape drawable area without stretching it. */
final class PhoneViewport {
    int x,y,w,h;

    void fit(int width,int height) {
        width=Math.max(width,1);
        height=Math.max(height,1);
        w=width;
        h=height;
        if((long)width*9>(long)height*16) w=(int)((long)height*16/9);
        else h=Math.max(1,(int)((long)width*9/16));
        x=(width-w)/2;
        y=(height-h)/2;
    }

    float aspect(){ return (float)w/h; }
}
