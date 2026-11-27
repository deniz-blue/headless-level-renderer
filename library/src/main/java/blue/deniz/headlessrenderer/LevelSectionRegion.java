package blue.deniz.headlessrenderer;

import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelDataManager;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import org.jetbrains.annotations.Nullable;

final class LevelSectionRegion extends RenderChunkRegion {
    private final ChunkSectionsLevel level;
    private final int westChunkX;
    private final int northChunkZ;
    private final PalettedContainer<BlockState>[][] nearbyChunks;

    @SuppressWarnings("unchecked")
    LevelSectionRegion(ChunkSectionsLevel level, SectionPos section) {
        super(null, 0, 0, null, ModelDataManager.EMPTY_SNAPSHOT);
        this.level = level;
        this.westChunkX = section.x() - 1;
        this.northChunkZ = section.z() - 1;
        this.nearbyChunks = new PalettedContainer[9][];
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) nearbyChunks[x * 3 + z] = level.chunkSections(westChunkX + x, northChunkZ + z);
        }
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int x = SectionPos.blockToSectionCoord(pos.getX()) - westChunkX;
        int z = SectionPos.blockToSectionCoord(pos.getZ()) - northChunkZ;
        if (x < 0 || x > 2 || z < 0 || z > 2) return level.getBlockState(pos);
        return level.blockState(nearbyChunks[x * 3 + z], pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return level.getBlockEntity(pos);
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return level.getShade(direction, shade);
    }

    @Override
    public float getShade(float normalX, float normalY, float normalZ, boolean shade) {
        return level.getShade(normalX, normalY, normalZ, shade);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return level.getBrightness(layer, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return level.getRawBrightness(pos, darkening);
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return level.getBlockTint(pos, resolver);
    }

    @Override
    public int getMinBuildHeight() {
        return level.getMinBuildHeight();
    }

    @Override
    public int getHeight() {
        return level.getHeight();
    }

    @Override
    public ModelData getModelData(BlockPos pos) {
        return ModelData.EMPTY;
    }

    @Override
    public @Nullable AuxiliaryLightManager getAuxLightManager(ChunkPos pos) {
        return level.getAuxLightManager(pos);
    }
}
