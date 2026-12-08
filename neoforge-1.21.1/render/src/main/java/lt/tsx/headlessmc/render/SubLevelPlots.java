package lt.tsx.headlessmc.render;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

final class SubLevelPlots {
    static final SubLevelPlots NONE = new SubLevelPlots(Long2ObjectMaps.emptyMap());
    private static final boolean SABLE_LOADED = ModList.get().isLoaded("sable");

    private final Long2ObjectMap<SubLevelPlot> plotOfColumn;

    private SubLevelPlots(Long2ObjectMap<SubLevelPlot> plotOfColumn) {
        this.plotOfColumn = plotOfColumn;
    }

    static List<SubLevelPlot> inLevel(Level level, float partialTick) {
        return SABLE_LOADED ? SableSubLevels.plots(level, partialTick) : List.of();
    }

    static SubLevelPlots of(Collection<SubLevelPlot> plots) {
        if (plots.isEmpty()) return NONE;
        Long2ObjectMap<SubLevelPlot> plotOfColumn = new Long2ObjectOpenHashMap<>();
        for (SubLevelPlot plot : plots) for (long column : plot.columns()) plotOfColumn.put(column, plot);
        return new SubLevelPlots(plotOfColumn);
    }

    @Nullable SubLevelPlot at(long column) {
        return plotOfColumn.get(column);
    }

    @Nullable SubLevelPlot at(BlockPos pos) {
        return at(ChunkPos.asLong(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())));
    }

    @Nullable SubLevelPlot at(SectionPos section) {
        return at(ChunkPos.asLong(section.x(), section.z()));
    }

    LongSet columns() {
        return plotOfColumn.keySet();
    }

    Matrix4f cameraRelative(Vec3 eye, BlockPos origin) {
        SubLevelPlot plot = at(origin);
        if (plot != null) return plot.cameraRelative(eye, origin);
        return new Matrix4f().translation((float) (origin.getX() - eye.x), (float) (origin.getY() - eye.y), (float) (origin.getZ() - eye.z));
    }

    Vec3 worldCentre(SectionPos section) {
        SubLevelPlot plot = at(section);
        return plot == null ? Vec3.atCenterOf(section.center()) : plot.toWorld(section);
    }

    Vec3 eyeFor(SectionPos section, Vec3 eye) {
        return eyeFor(at(section), eye);
    }

    PosedMinecraftCamera viewFrom(BlockPos pos, PosedMinecraftCamera worldView) {
        SubLevelPlot plot = at(pos);
        return plot == null ? worldView : plot.toPlot(worldView);
    }

    private static Vec3 eyeFor(@Nullable SubLevelPlot plot, Vec3 eye) {
        return plot == null ? eye : plot.toPlot(eye);
    }

    AABB worldBox(BlockPos pos, AABB box) {
        SubLevelPlot plot = at(pos);
        return plot == null ? box : plot.worldBounds();
    }
}
