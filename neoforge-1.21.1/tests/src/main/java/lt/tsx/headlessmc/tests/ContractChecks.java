package lt.tsx.headlessmc.tests;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.LevelView;
import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.world.level.Level;

public final class ContractChecks {
    private static final int PICTURE_WIDTH = 64;
    private static final int PICTURE_HEIGHT = 36;

    private ContractChecks() {
    }

    public static List<ContractCheck> all() {
        return List.of(new ContractCheck("picture_from_eyes", ContractChecks::pictureFromEyes));
    }

    private static CompletableFuture<Void> pictureFromEyes(Level level, CameraPose eyes) {
        LevelView view = LevelViews.open(level);
        return view.createCamera(eyes, PICTURE_WIDTH, PICTURE_HEIGHT).render()
            .whenComplete((frame, failure) -> view.close())
            .thenAccept(frame -> requireTwoColors(frame.pixels()));
    }

    private static void requireTwoColors(Image image) {
        require(image.width() == PICTURE_WIDTH && image.height() == PICTURE_HEIGHT, "picture is " + image.width() + "x" + image.height());
        Set<Integer> colors = new HashSet<>();
        byte[] rgba = image.rgba();
        for (int at = 0; at < rgba.length; at += 4) {
            colors.add((rgba[at] & 0xFF) << 16 | (rgba[at + 1] & 0xFF) << 8 | rgba[at + 2] & 0xFF);
        }
        require(colors.size() >= 2, "picture has " + colors.size() + " colors");
    }

    private static void require(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }
}
