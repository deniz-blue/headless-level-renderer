package lt.tsx.hlr.tests.server;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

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

    static Runnable install(BlockPos throwing, BlockPos unshadable) {
        return SwappedBlockEntityRenderer.install(BlockEntityType.CHEST, chest -> wrap(chest, throwing, unshadable));
    }

    private static BlockEntityRenderer<ChestBlockEntity> wrap(BlockEntityRenderer<ChestBlockEntity> chest, BlockPos throwing, BlockPos unshadable) {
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
}
