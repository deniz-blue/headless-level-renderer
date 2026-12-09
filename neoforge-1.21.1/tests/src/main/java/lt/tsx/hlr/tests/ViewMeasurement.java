package lt.tsx.hlr.tests;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.FrameStatistics;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.api.LevelCamera;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.PngEncoding;
import lt.tsx.hlr.api.RenderedFrame;
import lt.tsx.hlr.render.LevelViews;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

public final class ViewMeasurement {
    private static final String SECONDS_PROPERTY = "hlr.measureViewSeconds";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int FRAMES_PER_SECOND = 30;
    private static final int WIDTH = 854;
    private static final int HEIGHT = 480;
    private static final double CIRCLE_RADIUS = 32.0;
    private static final double BLOCKS_PER_SECOND = 8.0;
    private static final double EYE_ABOVE_SURFACE = 24.0;
    private static final String KEEP_FRAMES_PROPERTY = "hlr.measureViewKeepFrames";
    private static final int KEPT_FRAMES_FROM_SECOND = 3;
    private static final int KEPT_FRAMES_UNTIL_SECOND = 7;
    private static final Set<Integer> SAVED_SECONDS = Set.of(5, 15, 30);
    private static final Path SAVED_FRAMES = Path.of("level-pictures", "view-measurement");

    private final String side;
    private final LevelView view;
    private final LevelCamera camera;
    private final BlockPos centre;
    private final double eyeY;
    private final int seconds;
    private volatile long firstFrameNanos;
    private volatile int saveSecond;
    private int loggedSeconds;
    private final List<Image> keptFrames = new CopyOnWriteArrayList<>();

    private ViewMeasurement(String side, Level level, int seconds) {
        this.side = side;
        this.seconds = seconds;
        this.centre = level.getSharedSpawnPos();
        this.eyeY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, centre.getX(), centre.getZ()) + EYE_ABOVE_SURFACE;
        this.view = LevelViews.open(level);
        this.camera = view.createCamera(poseAt(0.0), WIDTH, HEIGHT);
        camera.startStreaming(FRAMES_PER_SECOND, this::frameDelivered);
        LOGGER.info("View measurement on the {} started around {}, {}x{} at {} frames per second", side, centre, WIDTH, HEIGHT, FRAMES_PER_SECOND);
    }

    public static boolean isAsked() {
        return Integer.getInteger(SECONDS_PROPERTY, 0) > 0;
    }

    public static ViewMeasurement start(String side, Level level) {
        return new ViewMeasurement(side, level, Integer.getInteger(SECONDS_PROPERTY));
    }

    public boolean tick() {
        if (firstFrameNanos == 0) {
            camera.takeStatistics();
            return true;
        }
        double elapsed = (System.nanoTime() - firstFrameNanos) / 1e9;
        camera.moveTo(poseAt(elapsed));
        if ((int) elapsed > loggedSeconds) {
            loggedSeconds = (int) elapsed;
            FrameStatistics statistics = camera.takeStatistics();
            LOGGER.info(
                "View measurement on the {} second {}: {} frames drawn, {} dropped, draw {} ms average {} ms max, {} game ticks at {} ms average {} ms max, cpu {} ms average {} ms max",
                side, loggedSeconds, statistics.framesDrawn(), statistics.framesDropped(),
                String.format("%.2f", statistics.drawMillisAverage()), String.format("%.2f", statistics.drawMillisMax()),
                statistics.gameTicks(), String.format("%.3f", statistics.tickMillisAverage()), String.format("%.3f", statistics.tickMillisMax()),
                String.format("%.3f", statistics.tickCpuMillisAverage()), String.format("%.3f", statistics.tickCpuMillisMax())
            );
            if (SAVED_SECONDS.contains(loggedSeconds)) saveSecond = loggedSeconds;
        }
        if (elapsed < seconds) return true;
        view.close();
        saveKeptFrames();
        LOGGER.info("View measurement on the {} finished", side);
        return false;
    }

    private CameraPose poseAt(double elapsedSeconds) {
        double angle = elapsedSeconds * BLOCKS_PER_SECOND / CIRCLE_RADIUS;
        double x = centre.getX() + 0.5 + CIRCLE_RADIUS * Math.cos(angle);
        double z = centre.getZ() + 0.5 + CIRCLE_RADIUS * Math.sin(angle);
        double towardsX = centre.getX() + 0.5 - x;
        double towardsZ = centre.getZ() + 0.5 - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-towardsX, towardsZ));
        float pitch = (float) Math.toDegrees(Math.atan2(EYE_ABOVE_SURFACE, CIRCLE_RADIUS));
        return new CameraPose(x, eyeY, z, yaw, pitch);
    }

    private void saveKeptFrames() {
        try {
            Path folder = SAVED_FRAMES.resolve(side + "-frames");
            Files.createDirectories(folder);
            for (int i = 0; i < keptFrames.size(); i++) Files.write(folder.resolve(String.format("%04d.png", i)), PngEncoding.encode(keptFrames.get(i)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void frameDelivered(RenderedFrame frame) {
        if (firstFrameNanos == 0) firstFrameNanos = System.nanoTime();
        double elapsed = (System.nanoTime() - firstFrameNanos) / 1e9;
        if (Boolean.getBoolean(KEEP_FRAMES_PROPERTY) && elapsed >= KEPT_FRAMES_FROM_SECOND && elapsed < KEPT_FRAMES_UNTIL_SECOND) keptFrames.add(frame.pixels());
        int second = saveSecond;
        if (second == 0) return;
        saveSecond = 0;
        try {
            Files.createDirectories(SAVED_FRAMES);
            Files.write(SAVED_FRAMES.resolve(side + "-second-" + second + ".png"), PngEncoding.encode(frame.pixels()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
