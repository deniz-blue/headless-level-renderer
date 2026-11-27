package blue.deniz.headlessrenderer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.function.Function;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

public final class SaveFolderLevel extends ChunkSectionsLevel {
    public SaveFolderLevel(Path saveFolder) {
        super(readFrom(new RegionFolder(saveFolder.resolve("region"))));
    }

    private static Function<ChunkPos, PalettedContainer<BlockState>[]> readFrom(RegionFolder regions) {
        return chunk -> {
            try {
                return sectionsFromNbt(regions.readChunk(chunk));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
    }
}
