package lt.tsx.hlr.render;

import com.google.common.collect.MapMaker;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Map;
import lt.tsx.hlr.render.mixin.ArmadilloAnimationsInvoker;
import lt.tsx.hlr.render.mixin.AxolotlAnimationsInvoker;
import lt.tsx.hlr.render.mixin.CamelAnimationsInvoker;
import lt.tsx.hlr.render.mixin.ConduitRotationAccessor;
import lt.tsx.hlr.render.mixin.CopperGolemAnimationsInvoker;
import lt.tsx.hlr.render.mixin.CreakingAnimationsInvoker;
import lt.tsx.hlr.render.mixin.RabbitAnimationsInvoker;
import lt.tsx.hlr.render.mixin.SpawnerSpinAccessor;
import lt.tsx.hlr.render.mixin.TrialSpawnerSpinAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.monster.creaking.Creaking;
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

    static void tick(ServerViewColumns columns, List<Viewpoint> viewpoints) {
        Level level = columns.level();
        int columnsInRange = viewpoints.stream().mapToInt(viewpoint -> (2 * viewpoint.distanceInChunks() + 1) * (2 * viewpoint.distanceInChunks() + 1)).sum();
        LongSet visited = new LongOpenHashSet(columnsInRange);
        for (Viewpoint viewpoint : viewpoints) {
            ChunkPos centre = viewpoint.centre();
            int distance = viewpoint.distanceInChunks();
            for (int x = centre.x() - distance; x <= centre.x() + distance; x++) {
                for (int z = centre.z() - distance; z <= centre.z() + distance; z++) {
                    LevelChunk chunk = visited.add(ChunkPos.pack(x, z)) ? columns.chunk(x, z) : null;
                    if (chunk != null) chunk.getBlockEntities().values().forEach(ServerViewAnimations::tick);
                }
            }
            AABB area = new AABB(
                (centre.x() - distance) * 16, level.getMinY(), (centre.z() - distance) * 16,
                (centre.x() + distance + 1) * 16, level.getMaxY() + 1, (centre.z() + distance + 1) * 16
            );
            columns.entities(area).forEach(ServerViewAnimations::tick);
        }
    }

    private static void tick(BlockEntity blockEntity) {
        Level level = blockEntity.getLevel();
        BlockPos pos = blockEntity.getBlockPos();
        BlockState state = blockEntity.getBlockState();
        if (blockEntity instanceof ChestBlockEntity chest) catchUp(chest, level, () -> ChestBlockEntity.lidAnimateTick(level, pos, state, chest));
        else if (blockEntity instanceof EnderChestBlockEntity chest) catchUp(chest, level, () -> EnderChestBlockEntity.lidAnimateTick(level, pos, state, chest));
        else if (blockEntity instanceof EnchantingTableBlockEntity table) catchUp(table, level, () -> EnchantingTableBlockEntity.bookAnimationTick(level, pos, state, table));
        else if (blockEntity instanceof SkullBlockEntity skull) catchUp(skull, level, () -> SkullBlockEntity.animation(level, pos, state, skull));
        else if (blockEntity instanceof ConduitBlockEntity conduit) catchUp(conduit, level, () -> turnConduit(conduit));
        else if (blockEntity instanceof SpawnerBlockEntity spawner) catchUp(spawner, level, () -> spinSpawnerMob(level, pos, spawner.getSpawner()));
        else if (blockEntity instanceof TrialSpawnerBlockEntity spawner) catchUp(spawner, level, () -> spinTrialSpawnerMob(level, spawner.getTrialSpawner()));
        else if (blockEntity instanceof VaultBlockEntity vault) catchUp(vault, level, vault.getClientData()::updateDisplayItemSpin);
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
        TrialSpawnerSpinAccessor spin = (TrialSpawnerSpinAccessor) spawner.getStateData();
        double delay = Math.max(0L, spin.hlr$nextMobSpawnsAt() - level.getGameTime());
        spin.hlr$setPreviousSpin(spin.hlr$spin());
        spin.hlr$setSpin((spin.hlr$spin() + state.spinningMobSpeed() / (delay + 200.0)) % 360.0);
    }

    private static void tick(Entity entity) {
        Level level = entity.level();
        if (entity instanceof Display display) {
            display.tick();
        } else if (entity instanceof Armadillo armadillo) {
            catchUp(armadillo, level, ((ArmadilloAnimationsInvoker) armadillo)::hlr$setupAnimationStates);
        } else if (entity instanceof Axolotl axolotl) {
            AxolotlAnimationsInvoker animations = (AxolotlAnimationsInvoker) axolotl;
            catchUp(axolotl, level, axolotl.isBaby() ? animations::hlr$tickBabyAnimations : animations::hlr$tickAdultAnimations);
        } else if (entity instanceof Camel camel) {
            catchUp(camel, level, ((CamelAnimationsInvoker) camel)::hlr$setupAnimationStates);
        } else if (entity instanceof CopperGolem golem && !golem.isNoAi()) {
            catchUp(golem, level, ((CopperGolemAnimationsInvoker) golem)::hlr$setupAnimationStates);
        } else if (entity instanceof Creaking creaking) {
            catchUp(creaking, level, ((CreakingAnimationsInvoker) creaking)::hlr$setupAnimationStates);
        } else if (entity instanceof Frog frog) {
            // Frog.tick starts and stops this animation only on a client.
            catchUp(frog, level, () -> frog.swimIdleAnimationState.animateWhen(frog.isInWater() && !frog.walkAnimation.isMoving(), frog.tickCount));
        } else if (entity instanceof Rabbit rabbit) {
            catchUp(rabbit, level, ((RabbitAnimationsInvoker) rabbit)::hlr$setupAnimationStates);
        }
    }

    private static void catchUp(Object animated, Level level, Runnable clientTick) {
        long now = level.getGameTime();
        Long last = LAST_ANIMATED_GAME_TIME.put(animated, now);
        long due = last == null || now - last > 1 ? TICKS_FOR_AN_ANIMATION_TO_SETTLE : now - last;
        for (long tick = 0; tick < due; tick++) clientTick.run();
    }
}
