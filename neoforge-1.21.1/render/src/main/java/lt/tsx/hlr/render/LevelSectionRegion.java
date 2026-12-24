package lt.tsx.hlr.render;

import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelDataManager;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

public final class LevelSectionRegion extends RenderChunkRegion {
    private static final int SIDE = 3;

    private final SectionCopies copies;
    private final boolean smoothLighting;
    private final @Nullable Quaternionfc plotRotation;
    private final int firstX;
    private final int firstY;
    private final int firstZ;
    private final SectionCopies.SectionCopy[] neighbourhood = new SectionCopies.SectionCopy[SIDE * SIDE * SIDE];

    LevelSectionRegion(SectionCopies copies, SectionPos section, boolean smoothLighting, @Nullable Quaternionfc plotRotation) {
        super(null, 0, 0, null, ModelDataManager.EMPTY_SNAPSHOT);
        this.copies = copies;
        this.smoothLighting = smoothLighting;
        this.plotRotation = plotRotation;
        this.firstX = section.x() - 1;
        this.firstY = section.y() - 1;
        this.firstZ = section.z() - 1;
        for (int x = 0; x < SIDE; x++) {
            for (int y = 0; y < SIDE; y++) {
                for (int z = 0; z < SIDE; z++) neighbourhood[index(x, y, z)] = copies.section(firstX + x, firstY + y, firstZ + z);
            }
        }
    }

    public boolean smoothLighting() {
        return smoothLighting;
    }

    private static int index(int x, int y, int z) {
        return (x * SIDE + y) * SIDE + z;
    }

    private SectionCopies.@Nullable SectionCopy sectionAt(BlockPos pos) {
        int x = SectionPos.blockToSectionCoord(pos.getX()) - firstX;
        int y = SectionPos.blockToSectionCoord(pos.getY()) - firstY;
        int z = SectionPos.blockToSectionCoord(pos.getZ()) - firstZ;
        if (x < 0 || x >= SIDE || y < 0 || y >= SIDE || z < 0 || z >= SIDE) return copies.sectionAt(pos);
        return neighbourhood[index(x, y, z)];
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return SectionCopies.blockState(sectionAt(pos), pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return SectionCopies.blockEntity(sectionAt(pos), pos);
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        if (shade && plotRotation != null) return copies.shadeFacingWorld(plotRotation.transform(new Vector3f(direction.step())));
        return copies.shade(direction, shade);
    }

    @Override
    public float getShade(float normalX, float normalY, float normalZ, boolean shade) {
        if (shade && plotRotation != null) return copies.shadeFacingWorld(plotRotation.transform(new Vector3f(normalX, normalY, normalZ)));
        return copies.shade(normalX, normalY, normalZ, shade);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return copies.getLightEngine();
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        SectionCopies.SectionCopy section = sectionAt(pos);
        return layer == LightLayer.SKY ? copies.skyLight(section, pos) : SectionCopies.blockLight(section, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        SectionCopies.SectionCopy section = sectionAt(pos);
        return Math.max(SectionCopies.blockLight(section, pos), copies.skyLight(section, pos) - darkening);
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return copies.getBlockTint(pos, resolver);
    }

    @Override
    public int getMinBuildHeight() {
        return copies.getMinBuildHeight();
    }

    @Override
    public int getHeight() {
        return copies.getHeight();
    }

    @Override
    public ModelData getModelData(BlockPos pos) {
        return SectionCopies.modelData(sectionAt(pos), pos);
    }

    @Override
    public @Nullable AuxiliaryLightManager getAuxLightManager(ChunkPos pos) {
        return null;
    }
}
