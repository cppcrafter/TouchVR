package ru.cardboard.hands;

public final class VrDrawingTest {
    private static void require(boolean valid, String what) {
        if (!valid) throw new AssertionError(what);
    }
    private static void approx(float actual, float expected) {
        require(Math.abs(actual - expected) < .0001f, "expected " + expected + ", got " + actual);
    }
    public static void main(String[] args) {
        VrDrawing d = new VrDrawing();
        require(!d.undo(), "empty undo");
        d.stroke(0, 0, true);
        require(d.count() == 1, "first point");
        approx(d.x0(0), d.x1(0));
        d.stroke(0, 0, true);
        require(d.count() == 1, "repeat ignored");
        d.stroke(.5f, .5f, true);
        require(d.count() == 2, "connected extension");
        approx(d.x0(1), 0); approx(d.x1(1), .5f);
        d.stroke(0, 0, false);
        d.setColor(0xff72d9a7);
        d.stroke(-.5f, -.5f, true);
        require(d.count() == 3 && d.color(2) == 0xff72d9a7, "new color/dot");
        approx(d.x0(2), d.x1(2));
        d.stroke(Float.NaN, 0, true);
        d.stroke(.8f, 0, true);
        require(d.count() == 4, "tracking break");
        approx(d.x0(3), d.x1(3));
        require(d.undo() && d.count() == 3, "undo one stroke");
        require(d.undo() && d.count() == 2, "undo second stroke");
        require(d.undo() && d.count() == 0, "undo entire connected stroke");
        d.stroke(-2f, .5f, true);
        d.stroke(2f, .5f, true);
        require(d.count() == 1, "crossing both edges");
        approx(d.x0(0), -1); approx(d.x1(0), 1); approx(d.y0(0), .5f);
        d.end();
        d.stroke(-2, 2, true);
        d.stroke(2, 2, true);
        require(d.count() == 1, "fully outside");
        d.clear();
        require(d.count() == 0, "clear");
        for (int i=0;i<VrDrawing.CAPACITY+4;i++) { d.stroke(i % 2, 0, true); d.end(); }
        require(d.count() == VrDrawing.CAPACITY, "bounded");
        approx(d.x0(d.count()-1), 1);
        require(d.undo() && d.count() == VrDrawing.CAPACITY-1, "ring undo");
        System.out.println("VR drawing tests passed");
    }
}
