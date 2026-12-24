package lt.tsx.hlr.tests.server;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

final class FailingChestRenderer {
    private static final RenderType WITHOUT_SHADER = new RenderType(
        "hlr_test_without_shader", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 256, false, false,
        () -> {
            throw new IllegalStateException("this shader never loads");
        },
        () -> {
        }
    ) {
    };

    private FailingChestRenderer() {
    }

    @SuppressWarnings("unchecked")
    static Runnable install(BlockPos throwing, BlockPos unshadable) {
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        try {
            Field field = BlockEntityRenderDispatcher.class.getDeclaredField("renderers");
            field.setAccessible(true);
            Map<BlockEntityType<?>, BlockEntityRenderer<?>> before = (Map<BlockEntityType<?>, BlockEntityRenderer<?>>) field.get(dispatcher);
            Map<BlockEntityType<?>, BlockEntityRenderer<?>> failing = new HashMap<>(before);
            failing.put(BlockEntityType.CHEST, wrap((BlockEntityRenderer<BlockEntity>) before.get(BlockEntityType.CHEST), throwing, unshadable));
            field.set(dispatcher, failing);
            return () -> set(field, dispatcher, before);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BlockEntityRenderer<BlockEntity> wrap(BlockEntityRenderer<BlockEntity> chest, BlockPos throwing, BlockPos unshadable) {
        return (blockEntity, partialTick, pose, buffers, light, overlay) -> {
            if (blockEntity.getBlockPos().equals(throwing)) throw new IllegalStateException("this chest cannot be drawn");
            if (blockEntity.getBlockPos().equals(unshadable)) drawWithoutShader(pose, buffers);
            else chest.render(blockEntity, partialTick, pose, buffers, light, overlay);
        };
    }

    private static void drawWithoutShader(PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer quad = buffers.getBuffer(WITHOUT_SHADER);
        for (int corner = 0; corner < 4; corner++) quad.addVertex(pose.last(), corner / 2, 1, (corner + 1) / 2 % 2).setColor(-1);
    }

    private static void set(Field field, BlockEntityRenderDispatcher dispatcher, Object renderers) {
        try {
            field.set(dispatcher, renderers);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
