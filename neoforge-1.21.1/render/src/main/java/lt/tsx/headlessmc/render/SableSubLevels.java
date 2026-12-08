package lt.tsx.headlessmc.render;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.joml.Matrix4d;

final class SableSubLevels {
    private SableSubLevels() {
    }

    static List<SubLevelPlot> plots(Level level, float partialTick) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return List.of();
        List<SubLevelPlot> plots = new ArrayList<>();
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved()) continue;
            Pose3dc pose = subLevel instanceof ClientSubLevel client ? client.renderPose(partialTick) : subLevel.logicalPose();
            LevelPlot plot = subLevel.getPlot();
            List<LevelChunk> chunks = new ArrayList<>();
            for (PlotChunkHolder holder : plot.getLoadedChunks()) {
                LevelChunk chunk = holder.getChunk();
                if (chunk != null) chunks.add(chunk);
            }
            plots.add(new SubLevelPlot(chunks, plot.getLightEngine(), pose.bakeIntoMatrix(new Matrix4d()), subLevel.boundingBox().toMojang()));
        }
        return plots;
    }
}
