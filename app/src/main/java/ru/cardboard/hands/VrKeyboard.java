package ru.cardboard.hands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Offline keyboard for the VR pointer, independent of Android and the active text field. */
public final class VrKeyboard {
    public enum Action { TEXT, BACKSPACE, ENTER, SHIFT, LANGUAGE, SYMBOLS }

    public static final class Key {
        public final String label;
        public final float weight;
        public final Action action;
        public final String text;
        private Key(String label, float weight, Action action, String text) {
            this.label = label;
            this.weight = weight;
            this.action = action;
            this.text = text;
        }
    }

    private boolean russian;
    private boolean shift;
    private boolean symbols;
    private List<List<Key>> cached;
    public boolean isRussian() { return russian; }
    public boolean isShifted() { return shift; }

    /** Call for every key before routing edit actions. True means no editor action is needed. */
    public boolean press(Key key) {
        switch (key.action) {
            case LANGUAGE: russian = !russian; symbols = false; shift = false; break;
            case SYMBOLS: symbols = !symbols; shift = false; break;
            case SHIFT: shift = !shift; break;
            case TEXT:
                if (shift && !symbols && !key.text.trim().isEmpty()) { shift = false; cached = null; }
                return false;
            default: return false;
        }
        cached = null;
        return true;
    }

    public List<List<Key>> rows() {
        if (cached != null) return cached;
        List<List<Key>> rows = new ArrayList<>();
        String[] layout = symbols
            ? new String[] {"1234567890", "@#$%&-+()_", "!?\"':;=/", ".,~^<>[]{}"}
            : russian ? new String[] {"йцукенгшщзх", "фывапролджэ", "ячсмитьбюъё"}
            : new String[] {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        for (int i = 0; i < layout.length; i++) {
            List<Key> row = new ArrayList<>();
            if (!symbols && i == layout.length - 1)
                row.add(command(shift ? "⇧*" : "⇧", 1.25f, Action.SHIFT));
            String letters = shift ? layout[i].toUpperCase(Locale.ROOT) : layout[i];
            letters.codePoints().forEach(cp -> row.add(text(new String(Character.toChars(cp)))));
            if (i == layout.length - 1) row.add(command("⌫", 1.25f, Action.BACKSPACE));
            rows.add(Collections.unmodifiableList(row));
        }
        List<Key> bottom = new ArrayList<>();
        bottom.add(command(symbols ? (russian ? "АБВ" : "ABC") : "123", 1.25f, Action.SYMBOLS));
        bottom.add(command(russian ? "РУ" : "EN", 1.25f, Action.LANGUAGE));
        bottom.add(new Key(russian ? "Пробел" : "Space", 4f, Action.TEXT, " "));
        bottom.add(text("."));
        bottom.add(command("↵", 1.5f, Action.ENTER));
        rows.add(Collections.unmodifiableList(bottom));
        return cached = Collections.unmodifiableList(rows);
    }

    private static Key text(String value) { return new Key(value, 1f, Action.TEXT, value); }
    private static Key command(String label, float weight, Action action) { return new Key(label, weight, action, ""); }
}

