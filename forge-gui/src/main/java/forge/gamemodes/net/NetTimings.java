package forge.gamemodes.net;

import java.util.Arrays;
import java.util.Locale;

/** Durations of one kind of netplay work, kept in memory and summarised in a single log line. */
public final class NetTimings {
    // Enough for a long Commander game; later samples only count
    private static final int MAX_SAMPLES = 50_000;

    private final long[] samples = new long[MAX_SAMPLES];
    private int count;

    public synchronized void record(final long nanos) {
        if (count < MAX_SAMPLES) {
            samples[count] = nanos;
        }
        count++;
    }

    /** "n=…, p50=… ms, p95=… ms, max=… ms" over everything recorded since the last call, then starts afresh. */
    public synchronized String summaryAndReset() {
        final int kept = Math.min(count, MAX_SAMPLES);
        final String summary;
        if (kept == 0) {
            summary = "n=0";
        } else {
            final long[] sorted = Arrays.copyOf(samples, kept);
            Arrays.sort(sorted);
            summary = String.format(Locale.ROOT, "n=%d, p50=%.2f ms, p95=%.2f ms, max=%.2f ms", count,
                    millis(sorted[(kept - 1) / 2]), millis(sorted[(int) Math.ceil(kept * 0.95) - 1]),
                    millis(sorted[kept - 1]));
        }
        count = 0;
        return summary;
    }

    private static double millis(final long nanos) {
        return nanos / 1_000_000.0;
    }
}
