package lt.tsx.headlessmc.tests;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.render.Picture;

public final class ContractChecks {
    private static final int PICTURE_WIDTH = 64;
    private static final int PICTURE_HEIGHT = 36;

    private ContractChecks() {
    }

    public static List<ContractCheck> all() {
        return List.of(
            new ContractCheck("registered_types", ContractChecks::registeredTypes),
            new ContractCheck("picture_from_eyes", ContractChecks::pictureFromEyes)
        );
    }

    private static void registeredTypes(Session session) {
        Registered registered = session.registered();
        require(registered.keys().contains(Picture.class), "keys " + registered.keys());
    }

    private static void pictureFromEyes(Session session) {
        Image image = session.read(new Picture(Optional.empty(), PICTURE_WIDTH, PICTURE_HEIGHT, Optional.empty()));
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
