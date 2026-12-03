package lt.tsx.headlessmc.render;

import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

public final class LevelViewDrawing {
    private static final ThreadLocal<Boolean> RUNNING = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Vector3f[]> ENTITY_LIGHT_DIRECTIONS = new ThreadLocal<>();

    private LevelViewDrawing() {
    }

    public static boolean isRunningOnThisThread() {
        return RUNNING.get();
    }

    public static Vector3f @Nullable [] entityLightDirectionsOnThisThread() {
        return ENTITY_LIGHT_DIRECTIONS.get();
    }

    static <T> T call(Supplier<T> drawing) {
        boolean wasRunning = RUNNING.get();
        RUNNING.set(true);
        try {
            return drawing.get();
        } finally {
            RUNNING.set(wasRunning);
        }
    }

    static <T> T callWithEntityLight(FaceShading shading, Supplier<T> drawing) {
        ENTITY_LIGHT_DIRECTIONS.set(shading.lightDirections());
        try {
            return call(drawing);
        } finally {
            ENTITY_LIGHT_DIRECTIONS.remove();
        }
    }

    static void run(Runnable drawing) {
        call(() -> {
            drawing.run();
            return null;
        });
    }
}
