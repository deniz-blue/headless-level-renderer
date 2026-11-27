package lt.tsx.headlessmc.render;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

record SubLevelPlot(List<LevelChunk> chunks, LevelLightEngine light, Matrix4dc plotToWorld, AABB worldBounds) {
    private static final boolean SABLE_LOADED = ModList.get().isLoaded("sable");

    static List<SubLevelPlot> inLevel(Level level, float partialTick) {
        return SABLE_LOADED ? SableSubLevels.plots(level, partialTick) : List.of();
    }

    LongSet columns() {
        LongSet columns = new LongOpenHashSet();
        for (LevelChunk chunk : chunks) columns.add(chunk.getPos().toLong());
        return columns;
    }

    Vec3 toWorld(SectionPos section) {
        Vector3d centre = plotToWorld.transformPosition(new Vector3d(section.center().getX() + 0.5, section.center().getY() + 0.5, section.center().getZ() + 0.5));
        return new Vec3(centre.x, centre.y, centre.z);
    }

    Vec3 toPlot(double x, double y, double z) {
        Vector3d local = plotToWorld.invert(new Matrix4d()).transformPosition(new Vector3d(x, y, z));
        return new Vec3(local.x, local.y, local.z);
    }
}
