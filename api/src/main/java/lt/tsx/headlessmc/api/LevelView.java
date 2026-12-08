package lt.tsx.headlessmc.api;

public interface LevelView extends AutoCloseable {
    default LevelCamera createCamera(CameraPose pose, int width, int height) {
        return createCamera(pose, width, height, LevelViewOptions.DEFAULT);
    }

    LevelCamera createCamera(CameraPose pose, int width, int height, LevelViewOptions options);

    boolean isClosed();

    @Override
    void close();
}
