package lt.tsx.headlessmc.api;

import java.util.Optional;
import java.util.concurrent.Executor;

public interface ViewableLevel {
    String id();

    Executor levelThread();

    LevelView openView();

    Optional<CameraPose> playerEyes();
}
