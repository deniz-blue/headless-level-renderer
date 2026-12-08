package lt.tsx.headlessmc.render;

import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

final class CopiedSectionRegion extends RenderSectionRegion {
    private SectionCopies copies;

    private CopiedSectionRegion() {
        super(null, 0, 0, 0, new SectionCopy[0]);
    }

    // RenderSectionRegion's only constructor reads a ClientLevel, which a server does not have.
    static CopiedSectionRegion of(SectionCopies copies) {
        CopiedSectionRegion region = UnsafeAllocation.withoutConstructor(CopiedSectionRegion.class);
        region.copies = copies;
        return region;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return copies.blockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return copies.blockState(pos).getFluidState();
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public CardinalLighting cardinalLighting() {
        return copies.cardinalLighting();
    }

    @Override
    public LevelLightEngine getLightEngine() {
        throw new UnsupportedOperationException("section copies keep light values, not a light engine");
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return copies.brightness(layer, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return copies.rawBrightness(pos, darkening);
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return copies.blockTint(pos, resolver);
    }

    @Override
    public int getMinY() {
        return copies.minY();
    }

    @Override
    public int getHeight() {
        return copies.height();
    }
}
