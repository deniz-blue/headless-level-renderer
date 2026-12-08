package lt.tsx.headlessmc.api;

public record LevelViewOptions(
    float brightness,
    float fieldOfView,
    int distanceInChunks,
    boolean smoothLighting
) {
    public static final LevelViewOptions DEFAULT = new LevelViewOptions(1.0F, 70.0F, 6, true);

    public LevelViewOptions {
        if (!(brightness >= 0.0F && brightness <= 1.0F)) throw new IllegalArgumentException("brightness must be within 0..1");
        if (!(fieldOfView >= 30.0F && fieldOfView <= 110.0F)) throw new IllegalArgumentException("fieldOfView must be within 30..110");
        if (distanceInChunks < 2 || distanceInChunks > 32) throw new IllegalArgumentException("distanceInChunks must be within 2..32");
    }

    public float distanceInBlocks() {
        return distanceInChunks * 16.0F;
    }
}
