package lt.tsx.headlessmc.render;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Viewpoint {
    private static final double SECTION_REACH = 14.0;

    private final CameraPose pose;
    private final LevelViewOptions options;
    private final boolean streaming;
    private final boolean awaitingFrame;
    private final ChunkPos centre;
    private final Frustum frustum;

    Viewpoint(CameraPose pose, int width, int height, LevelViewOptions options, boolean streaming, boolean awaitingFrame) {
        this.pose = pose;
        this.options = options;
        this.streaming = streaming;
        this.awaitingFrame = awaitingFrame;
        this.centre = new ChunkPos(BlockPos.containing(pose.x(), pose.y(), pose.z()));
        this.frustum = LevelCameraRenderer.frustum(pose, options, width, height);
    }

    CameraPose pose() {
        return pose;
    }

    ChunkPos centre() {
        return centre;
    }

    int distanceInChunks() {
        return options.distanceInChunks();
    }

    int copyDistanceInChunks() {
        return options.distanceInChunks() + 1;
    }

    boolean smoothLighting() {
        return options.smoothLighting();
    }

    boolean streaming() {
        return streaming;
    }

    boolean wantsFrames() {
        return streaming || awaitingFrame;
    }

    boolean needsCopyOf(long column) {
        return chunkDistance(column) <= copyDistanceInChunks();
    }

    boolean needsMeshOf(long column) {
        return chunkDistance(column) <= distanceInChunks();
    }

    boolean hasInRange(SectionPos section, SubLevelPlots plots) {
        SubLevelPlot plot = plots.at(section);
        return plot == null ? needsMeshOf(ChunkPos.asLong(section.x(), section.z())) : plot.worldBounds().intersects(range());
    }

    boolean mayShow(SectionPos section, SubLevelPlots plots) {
        Vec3 sectionCentre = plots.worldCentre(section);
        return frustum.isVisible(new AABB(sectionCentre, sectionCentre).inflate(SECTION_REACH));
    }

    AABB range() {
        double reach = options.distanceInBlocks();
        return new AABB(pose.x() - reach, pose.y() - reach, pose.z() - reach, pose.x() + reach, pose.y() + reach, pose.z() + reach);
    }

    private int chunkDistance(long column) {
        return Math.max(Math.abs(ChunkPos.getX(column) - centre.x), Math.abs(ChunkPos.getZ(column) - centre.z));
    }
}
