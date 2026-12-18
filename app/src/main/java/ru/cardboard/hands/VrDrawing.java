package ru.cardboard.hands;

/** Bounded, allocation-free ink buffer and gesture state. Coordinates are normalized to [-1,1]. */
public final class VrDrawing {
    static final int CAPACITY = 8192;
    private final float[] segments = new float[CAPACITY * 4];
    private final int[] colors = new int[CAPACITY];
    private final long[] strokes = new long[CAPACITY];
    private int start;
    private int size;
    private boolean active;
    private float px, py;
    private long strokeId;
    private int ink = 0xffe9976e;
    private float clipLo, clipHi;

    public void setColor(int argb) {
        if (ink == argb) return;
        end();
        ink = argb;
    }

    /** Pass pressed=false on release, or invalid coordinates to break across tracking loss. */
    public void stroke(float x, float y, boolean pressed) {
        if (!pressed || !Float.isFinite(x) || !Float.isFinite(y)) { end(); return; }
        // Limit extreme projected coordinates to keep clip arithmetic finite.
        x = Math.max(-10000f, Math.min(10000f, x));
        y = Math.max(-10000f, Math.min(10000f, y));
        if (!active) {
            active = true;
            strokeId++;
            px = x;
            py = y;
            if (inside(x, y)) append(x, y, x, y);
            return;
        }
        float dx = x - px, dy = y - py;
        if (dx * dx + dy * dy < .000004f && inside(px, py) == inside(x, y)) return;
        clipLo = 0f;
        clipHi = 1f;
        if (clip(-dx, px + 1f) && clip(dx, 1f - px) &&
            clip(-dy, py + 1f) && clip(dy, 1f - py)) {
            append(bound(px + clipLo * dx), bound(py + clipLo * dy),
                bound(px + clipHi * dx), bound(py + clipHi * dy));
        }
        px = x;
        py = y;
    }

    private boolean clip(float p, float q) {
        if (p == 0f) return q >= 0f;
        float t = q / p;
        if (p < 0f) {
            if (t > clipHi) return false;
            clipLo = Math.max(clipLo, t);
        } else {
            if (t < clipLo) return false;
            clipHi = Math.min(clipHi, t);
        }
        return true;
    }

    private static boolean inside(float x, float y) { return x >= -1f && x <= 1f && y >= -1f && y <= 1f; }
    private static float bound(float f) { return Math.max(-1f, Math.min(1f, f)); }

    private void append(float x0, float y0, float x1, float y1) {
        int slot = (start + size) % CAPACITY;
        if (size == CAPACITY) start = (start + 1) % CAPACITY;
        else size++;
        int offset = slot * 4;
        segments[offset] = x0;
        segments[offset + 1] = y0;
        segments[offset + 2] = x1;
        segments[offset + 3] = y1;
        colors[slot] = ink;
        strokes[slot] = strokeId;
    }

    public void end() { active = false; }
    public void clear() { start = size = 0; end(); }

    public boolean undo() {
        end();
        if (size == 0) return false;
        long last = strokes[slot(size - 1)];
        while (size > 0 && strokes[slot(size - 1)] == last) size--;
        return true;
    }

    private int slot(int index) { return (start + index) % CAPACITY; }
    public int count() { return size; }
    public float x0(int index) { return segments[slot(index) * 4]; }
    public float y0(int index) { return segments[slot(index) * 4 + 1]; }
    public float x1(int index) { return segments[slot(index) * 4 + 2]; }
    public float y1(int index) { return segments[slot(index) * 4 + 3]; }
    public int color(int index) { return colors[slot(index)]; }
}
