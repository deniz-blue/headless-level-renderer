package lt.tsx.headlessmc.render.server;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.createmod.catnip.client.render.model.ShadeSeparatedBufferSource;
import net.createmod.catnip.client.render.model.ShadeSeparatedResultConsumer;
import net.createmod.catnip.platform.NeoForgeClientHooksHelper;
import net.createmod.catnip.platform.services.ModClientHooksHelper;
import net.createmod.catnip.render.ShadedBlockSbbBuilder;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Locale;

// NeoForgeClientHooksHelper's constructor reads Ponder's ParticleEngineAccessor, a client mixin a dedicated server never applies.
public final class CatnipClientHooksWithoutParticles implements ModClientHooksHelper {
    private final NeoForgeClientHooksHelper hooks = allocateWithoutConstructor();

    private static NeoForgeClientHooksHelper allocateWithoutConstructor() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (NeoForgeClientHooksHelper) ((Unsafe) field.get(null)).allocateInstance(NeoForgeClientHooksHelper.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override public Locale getCurrentLocale() { return hooks.getCurrentLocale(); }
    @Override public <T extends ParticleOptions> Particle createParticleFromData(T data, ClientLevel level, double x, double y, double z, double mx, double my, double mz) { return null; }
    @Override public Minecraft getMinecraftFromScreen(Screen screen) { return hooks.getMinecraftFromScreen(screen); }
    @Override public boolean isKeyPressed(KeyMapping mapping) { return hooks.isKeyPressed(mapping); }
    @Override public void enableStencilBuffer(RenderTarget target) { hooks.enableStencilBuffer(target); }
    @Override public void renderFullFluidState(PoseStack ms, MultiBufferSource.BufferSource buffer, FluidState fluid) { hooks.renderFullFluidState(ms, buffer, fluid); }
    @Override public void bufferModel(BakedModel model, BlockPos pos, BlockAndTintGetter level, BlockState state, PoseStack poseStack, ShadeSeparatedBufferSource source) { hooks.bufferModel(model, pos, level, state, poseStack, source); }
    @Override public void bufferModel(BakedModel model, BlockPos pos, BlockAndTintGetter level, BlockState state, PoseStack poseStack, ShadeSeparatedResultConsumer consumer) { hooks.bufferModel(model, pos, level, state, poseStack, consumer); }
    @Override public void bufferBlocks(Iterator<BlockPos> positions, BlockAndTintGetter level, PoseStack poseStack, boolean fluids, ShadeSeparatedBufferSource source) { hooks.bufferBlocks(positions, level, poseStack, fluids, source); }
    @Override public void bufferBlocks(Iterator<BlockPos> positions, BlockAndTintGetter level, PoseStack poseStack, boolean fluids, ShadeSeparatedResultConsumer consumer) { hooks.bufferBlocks(positions, level, poseStack, fluids, consumer); }
    @Override public ShadedBlockSbbBuilder createSbbBuilder(BufferBuilder builder) { return hooks.createSbbBuilder(builder); }
    @Override public Iterable<RenderType> getRenderTypesForBlockModel(BlockState state, RandomSource random, BlockEntity be) { return hooks.getRenderTypesForBlockModel(state, random, be); }
    @Override public boolean doesBlockModelContainRenderType(RenderType layer, BlockState state, RandomSource random, BlockEntity be) { return hooks.doesBlockModelContainRenderType(layer, state, random, be); }
    @Override public void tesselateBlockVirtual(BlockRenderDispatcher dispatcher, BakedModel model, BlockState state, BlockPos pos, PoseStack poseStack, VertexConsumer consumer, boolean checkSides, RandomSource random, long seed, int overlay, RenderType type) { hooks.tesselateBlockVirtual(dispatcher, model, state, pos, poseStack, consumer, checkSides, random, seed, overlay, type); }
    @Override public void renderGuiGameElementModel(BlockRenderDispatcher dispatcher, MultiBufferSource.BufferSource buffer, PoseStack poseStack, BlockState state, BakedModel model, int color, BlockEntity be) { hooks.renderGuiGameElementModel(dispatcher, buffer, poseStack, state, model, color, be); }
    @Override public void renderVirtualBlockStateModel(BlockRenderDispatcher dispatcher, PoseStack poseStack, VertexConsumer consumer, BlockState state, BakedModel model, float red, float green, float blue, RenderType type) { hooks.renderVirtualBlockStateModel(dispatcher, poseStack, consumer, state, model, red, green, blue, type); }
    @Override public void vertexConsumerPutBulkDataWithAlpha(VertexConsumer consumer, PoseStack.Pose pose, BakedQuad quad, float red, float green, float blue, float alpha, int light, int overlay) { hooks.vertexConsumerPutBulkDataWithAlpha(consumer, pose, quad, red, green, blue, alpha, light, overlay); }
    @Override public BlockRenderDispatcher getBlockRenderDispatcher() { return hooks.getBlockRenderDispatcher(); }
    @Override public boolean chunkRenderTypeMatches(BlockState state, RenderType type) { return hooks.chunkRenderTypeMatches(state, type); }
    @Override public boolean fluidRenderTypeMatches(FluidState fluid, RenderType type) { return hooks.fluidRenderTypeMatches(fluid, type); }
}
