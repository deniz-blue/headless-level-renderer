package blue.deniz.headlessrenderer.server;

import com.mojang.logging.LogUtils;
import java.util.Arrays;
import org.slf4j.Logger;

final class TickTimings {
    private static final Logger LOGGER = LogUtils.getLogger();

    private long[] samples = new long[0];
    private int taken;
    private long started;
    private String label = "";

    void measure(String label, int ticks) {
        this.label = label;
        this.samples = new long[ticks];
        this.taken = 0;
    }

    void tickStarted() {
        started = System.nanoTime();
    }

    void tickFinished() {
        if (taken >= samples.length) return;
        samples[taken++] = System.nanoTime() - started;
        if (taken == samples.length) report();
    }

    private void report() {
        long[] sorted = samples.clone();
        Arrays.sort(sorted);
        double average = Arrays.stream(sorted).average().orElse(0) / 1.0E6;
        double p99 = sorted[Math.min(sorted.length - 1, (int) Math.ceil(sorted.length * 0.99) - 1)] / 1.0E6;
        LOGGER.info("tick timings {}: ticks={} average={}ms p99={}ms max={}ms", label, sorted.length, String.format("%.3f", average), String.format("%.3f", p99), String.format("%.3f", sorted[sorted.length - 1] / 1.0E6));
    }
}
