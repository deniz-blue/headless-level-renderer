package lt.tsx.hlr.render;

import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Map;
import lt.tsx.hlr.render.mixin.ArmadilloAnimationsInvoker;
import lt.tsx.hlr.render.mixin.CamelAnimationsInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

final class ServerViewAnimations {
    private static final int TICKS_FOR_A_LID_OR_BOOK_TO_SETTLE = 20;
    private static final Map<Object, Long> LAST_ANIMATED_GAME_TIME = new MapMaker().weakKeys().makeMap();

    private ServerViewAnimations() {
    }

    static void tick(ViewColumns columns, List<Viewpoint> viewpoints) {
        Level level = columns.level();
        LongSet visited = new LongOpenHashSet();
        for (Viewpoint viewpoint : viewpoints) {
            ChunkPos centre = viewpoint.centre();
            int distance = viewpoint.distanceInChunks();
            for (int x = centre.x - distance; x <= centre.x + distance; x++) {
                for (int z = centre.z - distance; z <= centre.z + distance; z++) {
                    LevelChunk chunk = visited.add(ChunkPos.asLong(x, z)) ? columns.chunk(x, z) : null;
                    if (chunk != null) chunk.getBlockEntities().values().forEach(ServerViewAnimations::tick);
                }
            }
            AABB area = new AABB(
                (centre.x - distance) * 16, level.getMinBuildHeight(), (centre.z - distance) * 16,
                (centre.x + distance + 1) * 16, level.getMaxBuildHeight(), (centre.z + distance + 1) * 16
            );
            columns.entities(area).forEach(ServerViewAnimations::tick);
        }
    }

    private static void tick(BlockEntity blockEntity) {
        Level level = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        BlockState state = blockEntity.getBlockState();
        Runnable clientTick;
        if (blockEntity instanceof ChestBlockEntity chest) clientTick = () -> ChestBlockEntity.lidAnimateTick(level, pos, state, chest);
        else if (blockEntity instanceof EnderChestBlockEntity chest) clientTick = () -> EnderChestBlockEntity.lidAnimateTick(level, pos, state, chest);
        else if (blockEntity instanceof EnchantingTableBlockEntity table) clientTick = () -> EnchantingTableBlockEntity.bookAnimationTick(level, pos, state, table);
        else return;
        for (int ticks = ticksDue(blockEntity, level); ticks > 0; ticks--) clientTick.run();
    }

    private static void tick(Entity entity) {
        if (entity instanceof Camel camel) {
            if (ticksDue(camel, camel.level()) > 0) ((CamelAnimationsInvoker) camel).hlr$setupAnimationStates();
        } else if (entity instanceof Armadillo armadillo) {
            if (ticksDue(armadillo, armadillo.level()) > 0) ((ArmadilloAnimationsInvoker) armadillo).hlr$setupAnimationStates();
        } else if (entity instanceof Frog frog) {
            // Frog.tick starts and stops this animation only on a client.
            if (ticksDue(frog, frog.level()) > 0) frog.swimIdleAnimationState.animateWhen(frog.isInWaterOrBubble() && !frog.walkAnimation.isMoving(), frog.tickCount);
        }
    }

    private static int ticksDue(Object animated, Level level) {
        long now = level.getGameTime();
        Long last = LAST_ANIMATED_GAME_TIME.put(animated, now);
        return last == null || now - last > 1 ? TICKS_FOR_A_LID_OR_BOOK_TO_SETTLE : (int) (now - last);
    }
}
