package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.LevelViewOptions;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Viewpoint {
    private static final double SECTION_REACH = 14.0;

    record Framing(CameraPose pose, int width, int height, LevelViewOptions options, boolean streaming) {
    }

    private final Framing framing;
    private final boolean awaitingFrame;
    private final ChunkPos centre;
    private final Frustum frustum;

    Viewpoint(CameraPose pose, int width, int height, LevelViewOptions options, boolean streaming, boolean awaitingFrame) {
        this.framing = new Framing(pose, width, height, options, streaming);
        this.awaitingFrame = awaitingFrame;
        this.centre = new ChunkPos(BlockPos.containing(pose.x(), pose.y(), pose.z()));
        this.frustum = LevelCameraRenderer.frustum(pose, options, width, height);
    }

    Framing framing() {
        return framing;
    }

    CameraPose pose() {
        return framing.pose();
    }

    ChunkPos centre() {
        return centre;
    }

    int distanceInChunks() {
        return framing.options().distanceInChunks();
    }

    int copyDistanceInChunks() {
        return framing.options().distanceInChunks() + 1;
    }

    boolean smoothLighting() {
        return framing.options().smoothLighting();
    }

    boolean streaming() {
        return framing.streaming();
    }

    boolean wantsFrames() {
        return framing.streaming() || awaitingFrame;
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
        double reach = framing.options().distanceInBlocks();
        CameraPose pose = framing.pose();
        return new AABB(pose.x() - reach, pose.y() - reach, pose.z() - reach, pose.x() + reach, pose.y() + reach, pose.z() + reach);
    }

    private int chunkDistance(long column) {
        return Math.max(Math.abs(ChunkPos.getX(column) - centre.x), Math.abs(ChunkPos.getZ(column) - centre.z));
    }
}
