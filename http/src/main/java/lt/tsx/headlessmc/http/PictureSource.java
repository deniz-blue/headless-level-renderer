package lt.tsx.headlessmc.http;

import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.render.Image;

@FunctionalInterface
public interface PictureSource {
    CompletableFuture<Image> takePicture(PictureRequest request);
}
