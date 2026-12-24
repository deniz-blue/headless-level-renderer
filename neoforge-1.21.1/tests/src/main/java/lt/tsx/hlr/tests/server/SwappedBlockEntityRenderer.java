package lt.tsx.hlr.tests.server;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

final class SwappedBlockEntityRenderer {
    private SwappedBlockEntityRenderer() {
    }

    @SuppressWarnings("unchecked")
    static <T extends BlockEntity> Runnable install(BlockEntityType<T> type, UnaryOperator<BlockEntityRenderer<T>> replacement) {
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        try {
            Field field = BlockEntityRenderDispatcher.class.getDeclaredField("renderers");
            field.setAccessible(true);
            Map<BlockEntityType<?>, BlockEntityRenderer<?>> before = (Map<BlockEntityType<?>, BlockEntityRenderer<?>>) field.get(dispatcher);
            Map<BlockEntityType<?>, BlockEntityRenderer<?>> swapped = new HashMap<>(before);
            swapped.put(type, replacement.apply((BlockEntityRenderer<T>) before.get(type)));
            field.set(dispatcher, swapped);
            return () -> set(field, dispatcher, before);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set(Field field, BlockEntityRenderDispatcher dispatcher, Object renderers) {
        try {
            field.set(dispatcher, renderers);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
