package forge.view.arcane.util;

/**
 * Timing curves for {@link Animation}, defined like CSS cubic-bezier curves.
 */
public enum Easing {
    LINEAR(0f, 0f, 1f, 1f),
    /** Fast start and a long, soft landing. The default for anything that moves. */
    EASE_OUT(0.16f, 1f, 0.3f, 1f),
    /** A gentler curve for opacity and colour. */
    STANDARD(0.22f, 0.61f, 0.36f, 1f),
    /** Overshoots by about 3% before settling, for things that pop into place. */
    SPRING(0.3f, 1.3f, 0.6f, 1f);

    private final float x1, y1, x2, y2;

    Easing(final float x1, final float y1, final float x2, final float y2) {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
    }

    /** Maps linear progress in [0, 1] to eased progress. */
    public float apply(final float t) {
        if (this == LINEAR || t <= 0f || t >= 1f) {
            return Math.max(0f, Math.min(1f, t));
        }
        return bezier(solveX(t), y1, y2);
    }

    // Finds the curve parameter whose x is t: Newton steps first, then bisection if they stall
    private float solveX(final float t) {
        float s = t;
        for (int i = 0; i < 8; i++) {
            final float error = bezier(s, x1, x2) - t;
            if (Math.abs(error) < 1e-4f) {
                return s;
            }
            final float slope = slope(s, x1, x2);
            if (Math.abs(slope) < 1e-6f) {
                break;
            }
            s -= error / slope;
        }
        float lo = 0f, hi = 1f;
        s = t;
        for (int i = 0; i < 20; i++) {
            final float x = bezier(s, x1, x2);
            if (Math.abs(x - t) < 1e-4f) {
                break;
            }
            if (x < t) {
                lo = s;
            } else {
                hi = s;
            }
            s = (lo + hi) / 2f;
        }
        return s;
    }

    // One axis of a cubic bezier from 0 to 1 with control points p1 and p2
    private static float bezier(final float s, final float p1, final float p2) {
        final float u = 1f - s;
        return 3f * u * u * s * p1 + 3f * u * s * s * p2 + s * s * s;
    }

    private static float slope(final float s, final float p1, final float p2) {
        final float u = 1f - s;
        return 3f * u * u * p1 + 6f * u * s * (p2 - p1) + 3f * s * s * (1f - p2);
    }
}
