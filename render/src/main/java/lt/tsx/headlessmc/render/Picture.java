package lt.tsx.headlessmc.render;

import java.util.Optional;
import lt.tsx.headlessmc.api.Default;
import lt.tsx.headlessmc.api.Description;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Key;

@Description("A rendered picture of the blocks around the camera; by default six chunks out, 70 degree field of view, full brightness, smooth lighting")
public record Picture(
    @Description("Where to look from; empty means the session player's eyes") Optional<CameraPose> camera,
    @Description("Width in pixels, 1..4096") @Default("854") int width,
    @Description("Height in pixels, 1..4096") @Default("480") int height,
    @Description("How to draw; empty means the defaults") Optional<LevelViewOptions> options
) implements Key<Image> {
    public static final int MAX_SIZE = 4096;

    public Picture {
        if (width < 1 || width > MAX_SIZE || height < 1 || height > MAX_SIZE) throw new IllegalArgumentException("picture size must be within 1..4096");
    }
}
