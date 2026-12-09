package lt.tsx.hlr.render;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.LevelCamera;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.LevelViewOptions;
import net.minecraft.server.level.ServerLevel;

public final class PictureViews {
    private static final long UNUSED_NANOS_BEFORE_CLOSING = Long.getLong("hlr.keptViewSeconds", 60) * 1_000_000_000L;
    private static final long NANOS_BETWEEN_MEMORY_CHECKS = 1_000_000_000L;
    private static final double LIVE_HEAP_FRACTION_THAT_IS_SHORT = 0.8;
    private static final Map<ServerLevel, MinecraftLevelView> KEPT = new HashMap<>();
    private static long lastMemoryCheckNanos;

    private PictureViews() {
    }

    public static LevelView borrow(ServerLevel level, CameraPose pose) {
        if (UNUSED_NANOS_BEFORE_CLOSING <= 0) return LevelViews.open(level);
        MinecraftLevelView kept = KEPT.get(level);
        if (kept != null && (kept.isClosed() || !kept.canTakePictureAt(pose))) {
            KEPT.remove(level);
            if (kept.hasCameras()) return LevelViews.open(level);
            kept.close();
            kept = null;
        }
        if (kept == null) {
            kept = (MinecraftLevelView) LevelViews.open(level);
            KEPT.put(level, kept);
        }
        return new Borrowed(kept);
    }

    static void closeUnused() {
        if (KEPT.isEmpty()) return;
        boolean memoryIsShort = memoryIsShort();
        for (Iterator<MinecraftLevelView> views = KEPT.values().iterator(); views.hasNext(); ) {
            MinecraftLevelView view = views.next();
            if (view.isClosed()) {
                views.remove();
            } else if (view.hasBeenWithoutCamerasFor(memoryIsShort ? 0 : UNUSED_NANOS_BEFORE_CLOSING)) {
                view.close();
                views.remove();
            }
        }
    }

    static void forgetAll() {
        KEPT.clear();
    }

    private static boolean memoryIsShort() {
        long now = System.nanoTime();
        if (now - lastMemoryCheckNanos < NANOS_BETWEEN_MEMORY_CHECKS) return false;
        lastMemoryCheckNanos = now;
        long live = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            MemoryUsage afterCollection = pool.getType() == MemoryType.HEAP ? pool.getCollectionUsage() : null;
            if (afterCollection != null) live += afterCollection.getUsed();
        }
        return live > Runtime.getRuntime().maxMemory() * LIVE_HEAP_FRACTION_THAT_IS_SHORT;
    }

    private static final class Borrowed implements LevelView {
        private final MinecraftLevelView view;
        private final List<LevelCamera> cameras = new CopyOnWriteArrayList<>();

        private Borrowed(MinecraftLevelView view) {
            this.view = view;
        }

        @Override
        public LevelCamera createCamera(CameraPose pose, int width, int height, LevelViewOptions options) {
            LevelCamera camera = view.createCamera(pose, width, height, options);
            cameras.add(camera);
            return camera;
        }

        @Override
        public boolean isClosed() {
            return view.isClosed();
        }

        @Override
        public void close() {
            cameras.forEach(LevelCamera::close);
        }
    }
}
