package lt.tsx.headlessmc.api;

public final class FrameStatisticsCounter {
    private int framesDrawn;
    private int framesDropped;
    private long drawNanos;
    private long drawNanosMax;
    private int gameTicks;
    private long tickNanos;
    private long tickNanosMax;
    private long tickCpuNanos;
    private long tickCpuNanosMax;
    private long nanosSinceTick;
    private long cpuNanosSinceTick;

    public synchronized void frameDrawn(long nanos) {
        framesDrawn++;
        drawNanos += nanos;
        drawNanosMax = Math.max(drawNanosMax, nanos);
    }

    public synchronized void frameDropped() {
        framesDropped++;
    }

    public synchronized void gameTicked(long nanos, long cpuNanos) {
        gameTicks++;
        nanos += nanosSinceTick;
        cpuNanos += cpuNanosSinceTick;
        nanosSinceTick = cpuNanosSinceTick = 0;
        tickNanos += nanos;
        tickNanosMax = Math.max(tickNanosMax, nanos);
        tickCpuNanos += cpuNanos;
        tickCpuNanosMax = Math.max(tickCpuNanosMax, cpuNanos);
    }

    public synchronized void gameThreadWorkedBetweenTicks(long nanos, long cpuNanos) {
        nanosSinceTick += nanos;
        cpuNanosSinceTick += cpuNanos;
    }

    public synchronized FrameStatistics takeStatistics() {
        FrameStatistics statistics = new FrameStatistics(
            framesDrawn, framesDropped, millis(drawNanos, framesDrawn), drawNanosMax / 1e6,
            gameTicks, millis(tickNanos, gameTicks), tickNanosMax / 1e6, millis(tickCpuNanos, gameTicks), tickCpuNanosMax / 1e6
        );
        framesDrawn = framesDropped = gameTicks = 0;
        drawNanos = drawNanosMax = tickNanos = tickNanosMax = tickCpuNanos = tickCpuNanosMax = 0;
        return statistics;
    }

    private static double millis(long nanos, int count) {
        return count == 0 ? 0.0 : nanos / 1e6 / count;
    }
}
