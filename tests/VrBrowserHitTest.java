package ru.cardboard.hands;

public final class VrBrowserHitTest {
    private static int assertions;
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Hit zone "+assertions);
        assertions++;
    }
    public static void main(String[] ignored) {
        float border=58f/590f;
        check(VrBrowser.isDrag(0,0));
        check(VrBrowser.isDrag(.724f,.09f));
        check(!VrBrowser.isDrag(.725f,.09f));
        check(!VrBrowser.isDrag(.1f,border));
        check(!VrBrowser.isDrag(.1f,.8f));
        check(!VrBrowser.isDrag(.9f,.02f));
        check(!VrBrowser.isClose(.874f,.09f));
        check(VrBrowser.isClose(.875f,.09f));
        check(!VrBrowser.isClose(.9f,border));
        check(!VrBrowser.isDrag(-.1f,.02f));
        check(!VrBrowser.isDrag(Float.NaN,.02f));
        check(!VrBrowser.isClose(.9f,-.02f));
        System.out.println("Browser hit zones: "+assertions+" checks passed");
    }
}
