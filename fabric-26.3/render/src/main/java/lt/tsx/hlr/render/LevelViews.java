package lt.tsx.hlr.render;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.render.server.HeadlessClient;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

public final class LevelViews {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<MinecraftLevelView> OPEN = new CopyOnWriteArrayList<>();
    private static HeadlessClient renderThread;

    private LevelViews() {
    }

    public static LevelView open(ServerLevel level) {
        MinecraftLevelView view = new MinecraftLevelView(level, renderThread(level));
        OPEN.add(view);
        return view;
    }

    public static void tickServerViews() {
        MinecraftLevelCamera.serverTicked();
        if (renderThread == null) return;
        renderThread.startFailure().ifPresent(failure -> OPEN.forEach(view -> view.fail(failure)));
        if (!renderThread.isStarted()) return;
        for (MinecraftLevelView view : OPEN) tick(view);
        PictureViews.closeUnused();
    }

    public static void closeServerViews() {
        PictureViews.forgetAll();
        OPEN.forEach(MinecraftLevelView::close);
        OPEN.clear();
    }

    static boolean renderThreadStarted() {
        return renderThread != null && renderThread.isStarted();
    }

    public static void sectionChanged(Level level, int sectionX, int sectionY, int sectionZ) {
        if (OPEN.isEmpty()) return;
        long section = SectionPos.asLong(sectionX, sectionY, sectionZ);
        for (MinecraftLevelView view : OPEN) if (view.level() == level) view.sectionChanged(section);
    }

    // LevelRenderer.setBlockDirty: a block change can change the meshes of every section within one block of it.
    public static void blockChanged(Level level, BlockPos pos) {
        if (OPEN.isEmpty()) return;
        for (int x = SectionPos.blockToSectionCoord(pos.getX() - 1); x <= SectionPos.blockToSectionCoord(pos.getX() + 1); x++) {
            for (int y = SectionPos.blockToSectionCoord(pos.getY() - 1); y <= SectionPos.blockToSectionCoord(pos.getY() + 1); y++) {
                for (int z = SectionPos.blockToSectionCoord(pos.getZ() - 1); z <= SectionPos.blockToSectionCoord(pos.getZ() + 1); z++) {
                    sectionChanged(level, x, y, z);
                }
            }
        }
    }

    private static void tick(MinecraftLevelView view) {
        if (view.isClosed()) {
            OPEN.remove(view);
            return;
        }
        try {
            view.tick();
        } catch (RuntimeException e) {
            LOGGER.error("A level view failed on the game thread", e);
            view.fail(e);
        }
    }

    private static synchronized HeadlessClient renderThread(ServerLevel level) {
        if (renderThread == null) renderThread = HeadlessClient.start(level.getServer().getServerDirectory(), level.getServer().services(), level.getServer().getProxy());
        return renderThread;
    }
}
