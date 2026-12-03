package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.Default;
import lt.tsx.headlessmc.api.Description;

@Description("How a picture or view is drawn; Minecraft's own video settings of the same names")
public record LevelViewOptions(
    @Description("Brightness, 0 (Moody) to 1 (Bright)") @Default("1") float brightness,
    @Description("Vertical field of view in degrees, 30..110") @Default("70") float fieldOfView,
    @Description("Chunks drawn around the camera, 2..32") @Default("6") int distanceInChunks,
    @Description("Smooth lighting") @Default("true") boolean smoothLighting
) {
    public static final LevelViewOptions DEFAULT = new LevelViewOptions(1.0F, 70.0F, 6, true);

    public LevelViewOptions {
        if (!(brightness >= 0.0F && brightness <= 1.0F)) throw new IllegalArgumentException("brightness must be within 0..1");
        if (!(fieldOfView >= 30.0F && fieldOfView <= 110.0F)) throw new IllegalArgumentException("fieldOfView must be within 30..110");
        if (distanceInChunks < 2 || distanceInChunks > 32) throw new IllegalArgumentException("distanceInChunks must be within 2..32");
    }

    float distanceInBlocks() {
        return distanceInChunks * 16.0F;
    }
}
