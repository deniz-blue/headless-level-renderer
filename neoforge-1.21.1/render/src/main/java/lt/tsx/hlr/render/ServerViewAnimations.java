package lt.tsx.hlr.render;

import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Map;
import lt.tsx.hlr.render.mixin.ArmadilloAnimationsInvoker;
import lt.tsx.hlr.render.mixin.CamelAnimationsInvoker;
import lt.tsx.hlr.render.mixin.ConduitRotationAccessor;
import lt.tsx.hlr.render.mixin.SpawnerSpinAccessor;
import lt.tsx.hlr.render.mixin.TrialSpawnerSpinAccessor;
import lt.tsx.hlr.render.mixin.VaultClientDataInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawner;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawnerState;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

final class ServerViewAnimations {
    private static final int TICKS_FOR_AN_ANIMATION_TO_SETTLE = 20;
    private static final Map<Object, Long> LAST_ANIMATED_GAME_TIME = new MapMaker().weakKeys().makeMap();

    private ServerViewAnimations() {
    }

    static void tick(ViewColumns columns, List<Viewpoint> viewpoints) {
        Level level = columns.level();
        int columnsInRange = viewpoints.stream().mapToInt(viewpoint -> (2 * viewpoint.distanceInChunks() + 1) * (2 * viewpoint.distanceInChunks() + 1)).sum();
        LongSet visited = new LongOpenHashSet(columnsInRange);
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
        else if (blockEntity instanceof SkullBlockEntity skull) clientTick = () -> SkullBlockEntity.animation(level, pos, state, skull);
        else if (blockEntity instanceof ConduitBlockEntity conduit) clientTick = () -> turnConduit(conduit);
        else if (blockEntity instanceof SpawnerBlockEntity spawner) clientTick = () -> spinSpawnerMob(level, pos, spawner.getSpawner());
        else if (blockEntity instanceof TrialSpawnerBlockEntity spawner) clientTick = () -> spinTrialSpawnerMob(level, spawner.getTrialSpawner());
        else if (blockEntity instanceof VaultBlockEntity vault) clientTick = ((VaultClientDataInvoker) vault.getClientData())::hlr$updateDisplayItemSpin;
        else return;
        for (int ticks = ticksDue(blockEntity, level); ticks > 0; ticks--) clientTick.run();
    }

    private static void turnConduit(ConduitBlockEntity conduit) {
        if (!conduit.isActive()) return;
        ConduitRotationAccessor rotation = (ConduitRotationAccessor) conduit;
        rotation.hlr$setActiveRotation(rotation.hlr$activeRotation() + 1);
    }

    private static void spinSpawnerMob(Level level, BlockPos pos, BaseSpawner spawner) {
        SpawnerSpinAccessor spin = (SpawnerSpinAccessor) spawner;
        spin.hlr$setPreviousSpin(spawner.getSpin());
        if (spin.hlr$isNearPlayer(level, pos)) spin.hlr$setSpin((spawner.getSpin() + 1000.0F / (spin.hlr$spawnDelay() + 200.0F)) % 360.0);
    }

    private static void spinTrialSpawnerMob(Level level, TrialSpawner spawner) {
        TrialSpawnerState state = spawner.getState();
        if (!state.hasSpinningMob()) return;
        TrialSpawnerSpinAccessor spin = (TrialSpawnerSpinAccessor) spawner.getData();
        double delay = Math.max(0L, spin.hlr$nextMobSpawnsAt() - level.getGameTime());
        spin.hlr$setPreviousSpin(spin.hlr$spin());
        spin.hlr$setSpin((spin.hlr$spin() + state.spinningMobSpeed() / (delay + 200.0)) % 360.0);
    }

    private static void tick(Entity entity) {
        if (entity instanceof Display display) {
            display.tick();
        } else if (entity instanceof Camel camel) {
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
        return last == null || now - last > 1 ? TICKS_FOR_AN_ANIMATION_TO_SETTLE : (int) (now - last);
    }
}
