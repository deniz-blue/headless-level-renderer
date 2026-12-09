package lt.tsx.hlr.api;

import java.util.Optional;
import java.util.concurrent.Executor;

public interface ViewableLevel {
    String id();

    Executor levelThread();

    LevelView openView();

    default LevelView openViewForPicture(CameraPose pose) {
        return openView();
    }

    Optional<CameraPose> playerEyes();
}
