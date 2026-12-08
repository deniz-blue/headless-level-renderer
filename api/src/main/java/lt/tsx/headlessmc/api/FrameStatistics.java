package lt.tsx.headlessmc.api;

public record FrameStatistics(
    int framesDrawn,
    int framesDropped,
    double drawMillisAverage,
    double drawMillisMax,
    int gameTicks,
    double tickMillisAverage,
    double tickMillisMax,
    double tickCpuMillisAverage,
    double tickCpuMillisMax
) {
}
