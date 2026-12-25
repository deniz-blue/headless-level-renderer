package lt.tsx.hlr.render;

import lt.tsx.hlr.api.LevelView;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import lt.tsx.hlr.render.server.HeadlessClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

public final class LevelViews {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<MinecraftLevelView> OPEN = new CopyOnWriteArrayList<>();
    private static final int CLIENT_LOOPS_PER_FRAME = 4;
    private static final int UNLIMITED_FRAMES_PER_SECOND = 260;
    private static final long UNUSED_NANOS_BEFORE_RELEASING_MODELS = Long.getLong("hlr.releaseAfterSeconds", 300) * 1_000_000_000L;
    private static HeadlessClient serverRenderThread;
    private static long lastServerViewNanos;
    private static int clientStreams;
    private static boolean clientLoopFollowsStreams;
    private static boolean clientViewsTicking;
    private static boolean freedMemoryAwaitsReturn;

    private LevelViews() {
    }

    public static LevelView open(Level level) {
        MinecraftLevelView view = new MinecraftLevelView(level, renderThreadFor(level));
        OPEN.add(view);
        return view;
    }

    public static void tickServerViews() {
        MinecraftLevelCamera.serverTicked();
        if (serverRenderThread == null) return;
        serverRenderThread.loadFailure().ifPresent(failure -> OPEN.forEach(view -> view.fail(failure)));
        loadOrReleaseModelsAndTextures();
        returnFreedMemoryIfNobodyIsOnline();
        if (!serverRenderThread.isReady()) return;
        for (MinecraftLevelView view : OPEN) if (view.level() instanceof ServerLevel) tick(view);
        PictureViews.closeUnused();
    }

    private static void loadOrReleaseModelsAndTextures() {
        if (serverRenderThread.takeFinishedLoad()) freedMemoryAwaitsReturn = true;
        if (hasOpenServerViews()) {
            lastServerViewNanos = System.nanoTime();
            serverRenderThread.loadModelsAndTexturesIfReleased();
        } else if (UNUSED_NANOS_BEFORE_RELEASING_MODELS > 0 && System.nanoTime() - lastServerViewNanos > UNUSED_NANOS_BEFORE_RELEASING_MODELS) {
            releaseUnusedModelsAndTextures();
        }
    }

    public static boolean releaseUnusedModelsAndTextures() {
        if (serverRenderThread == null || !serverRenderThread.isReady() || hasOpenServerViews()) return false;
        serverRenderThread.releaseModelsAndTextures();
        SectionMeshing.closeFreePacks();
        freedMemoryAwaitsReturn = true;
        return true;
    }

    // Giving memory back takes a full garbage collection, which stops the whole server for most of a second.
    private static void returnFreedMemoryIfNobodyIsOnline() {
        if (!freedMemoryAwaitsReturn || hasOpenServerViews() || ServerLifecycleHooks.getCurrentServer().getPlayerCount() > 0) return;
        freedMemoryAwaitsReturn = false;
        serverRenderThread.execute(FreedMemory::returnToOperatingSystem);
    }

    private static boolean hasOpenServerViews() {
        return OPEN.stream().anyMatch(view -> view.level() instanceof ServerLevel && !view.isClosed());
    }

    public static void closeServerViews() {
        PictureViews.forgetAll();
        for (MinecraftLevelView view : OPEN) {
            if (!(view.level() instanceof ServerLevel)) continue;
            view.close();
            OPEN.remove(view);
        }
    }

    public static void runOnServerRenderThread(Runnable task) {
        CompletableFuture.runAsync(task, serverRenderThread).join();
    }

    static boolean serverRenderThreadReady() {
        return serverRenderThread != null && serverRenderThread.isReady();
    }

    private static void tickClientViews() {
        if (!OPEN.isEmpty()) SodiumTextureAnimation.markBlockSpritesActive();
        Level current = Minecraft.getInstance().level;
        for (MinecraftLevelView view : OPEN) {
            if (!(view.level() instanceof ClientLevel)) continue;
            if (view.level() != current) view.close();
            tick(view);
        }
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
        } catch (RuntimeException | Error e) {
            LOGGER.error("A level view failed on the game thread", e);
            view.fail(e);
        }
    }

    public static void setClientLoopFollowsStreams(boolean follows) {
        clientLoopFollowsStreams = follows;
    }

    static void clientStreamStarted(int framesPerSecond) {
        clientStreams++;
        if (!clientLoopFollowsStreams) return;
        Minecraft minecraft = Minecraft.getInstance();
        int loops = Math.min(UNLIMITED_FRAMES_PER_SECOND, framesPerSecond * CLIENT_LOOPS_PER_FRAME);
        if (minecraft.getWindow().getFramerateLimit() < loops) minecraft.getWindow().setFramerateLimit(loops);
    }

    static void clientStreamStopped() {
        if (--clientStreams > 0 || !clientLoopFollowsStreams) return;
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.getWindow().setFramerateLimit(minecraft.options.framerateLimit().get());
    }

    private static Executor renderThreadFor(Level level) {
        if (level instanceof ServerLevel server) return serverRenderThread(server);
        tickClientViewsFromNowOn();
        return Minecraft.getInstance();
    }

    private static synchronized void tickClientViewsFromNowOn() {
        if (clientViewsTicking) return;
        clientViewsTicking = true;
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, ClientTickEvent.Post.class, event -> tickClientViews());
    }

    private static synchronized HeadlessClient serverRenderThread(ServerLevel level) {
        if (serverRenderThread == null) {
            serverRenderThread = HeadlessClient.start(level.getServer().getServerDirectory(), level.getServer().getSessionService(), level.getServer().getProxy());
            lastServerViewNanos = System.nanoTime();
        }
        return serverRenderThread;
    }
}
