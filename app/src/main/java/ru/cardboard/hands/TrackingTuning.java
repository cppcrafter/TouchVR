package ru.cardboard.hands;

/** Immutable tracking controls; safe to publish between UI and GL threads. */
public final class TrackingTuning {
    public static final TrackingTuning DEFAULT = new TrackingTuning(2.2f, 8f, 2.0f, 42, .10f, 300);
    public final float minCutoff, beta, derivativeCutoff, touchDepth;
    public final int predictionMs, okHoldMs;
    public TrackingTuning(float minCutoff, float beta, float derivativeCutoff, int predictionMs, float touchDepth, int okHoldMs) {
        this.minCutoff = limit(minCutoff, .1f, 30f, 2.2f);
        this.beta = limit(beta, 0, 40f, 8f);
        this.derivativeCutoff = limit(derivativeCutoff, .1f, 30f, 2f);
        this.predictionMs = Math.max(0, Math.min(60, predictionMs));
        this.touchDepth = limit(touchDepth, .025f, .18f, .10f);
        this.okHoldMs = Math.max(150, Math.min(1000, okHoldMs));
    }
    private static float limit(float v, float low, float high, float fallback) {
        return Float.isFinite(v) ? Math.max(low, Math.min(high, v)) : fallback;
    }
}
