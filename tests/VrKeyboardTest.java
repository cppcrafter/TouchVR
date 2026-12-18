package ru.cardboard.hands;
public final class VrKeyboardTest {
    private static int total;
    private static void test(boolean b) { if(!b) throw new AssertionError("test "+total);total++; }
    private static VrKeyboard.Key action(VrKeyboard k,VrKeyboard.Action a) {
        return k.rows().stream().flatMap(java.util.List::stream).filter(v->v.action==a).findFirst().orElseThrow();
    }
    public static void main(String[] args) {
        VrKeyboard k=new VrKeyboard();
        test(k.rows().size()==4 && k.rows().get(0).get(0).text.equals("q"));
        test(k.press(action(k,VrKeyboard.Action.LANGUAGE)));
        test(k.rows().get(0).get(0).text.equals("й"));
        test(k.press(action(k,VrKeyboard.Action.SHIFT)));
        VrKeyboard.Key letter=k.rows().get(0).get(0);
        test(letter.text.equals("Й")&&!k.press(letter));
        test(k.rows().get(0).get(0).text.equals("й"));
        test(k.press(action(k,VrKeyboard.Action.SYMBOLS)));
        test(k.rows().size()==5 && k.rows().get(0).get(0).text.equals("1"));
        test(!k.press(action(k,VrKeyboard.Action.BACKSPACE)));
        test(!k.press(action(k,VrKeyboard.Action.ENTER)));
        test(k.rows().stream().flatMap(java.util.List::stream).anyMatch(x->x.text.equals(" ")));
        System.out.println(total+" keyboard assertions passed");
    }
}
