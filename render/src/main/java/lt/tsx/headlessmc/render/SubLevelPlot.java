package lt.tsx.headlessmc.render;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

record SubLevelPlot(List<LevelChunk> chunks, LevelLightEngine light, Matrix4dc plotToWorld, AABB worldBounds) {
    LongSet columns() {
        LongSet columns = new LongOpenHashSet();
        for (LevelChunk chunk : chunks) columns.add(chunk.getPos().toLong());
        return columns;
    }

    Matrix4f cameraRelative(Vec3 eye, BlockPos origin) {
        return new Matrix4f(new Matrix4d().translation(-eye.x, -eye.y, -eye.z).mul(plotToWorld).translate(origin.getX(), origin.getY(), origin.getZ()));
    }

    Vec3 toWorld(SectionPos section) {
        Vector3d centre = plotToWorld.transformPosition(new Vector3d(section.center().getX() + 0.5, section.center().getY() + 0.5, section.center().getZ() + 0.5));
        return new Vec3(centre.x, centre.y, centre.z);
    }

    Vec3 toPlot(Vec3 world) {
        Vector3d local = plotToWorld.invert(new Matrix4d()).transformPosition(new Vector3d(world.x, world.y, world.z));
        return new Vec3(local.x, local.y, local.z);
    }

    Quaternionf rotation() {
        return new Quaternionf(plotToWorld.getNormalizedRotation(new Quaterniond()));
    }

    PosedMinecraftCamera toPlot(PosedMinecraftCamera world) {
        return new PosedMinecraftCamera(toPlot(world.getPosition()), rotation().conjugate().mul(world.rotation()));
    }
}
