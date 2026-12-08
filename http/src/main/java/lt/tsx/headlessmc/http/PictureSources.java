package lt.tsx.headlessmc.http;

import java.util.List;
import java.util.Optional;

public interface PictureSources {
    List<String> names();

    Optional<PictureSource> find(String name);
}
