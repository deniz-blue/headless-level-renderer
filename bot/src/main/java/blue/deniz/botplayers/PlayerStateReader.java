package blue.deniz.botplayers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class PlayerStateReader {
    private static final double NEARBY_RADIUS = 16.0;
    private static final int NEARBY_LIMIT = 32;

    private PlayerStateReader() {
    }

    static PlayerState read(ServerPlayer player, Set<PlayerStateField> fields) {
        return new PlayerState(
            fields.contains(PlayerStateField.POSITION) ? position(player) : null,
            fields.contains(PlayerStateField.LOOK) ? new PlayerState.Look(player.getYRot(), player.getXRot()) : null,
            fields.contains(PlayerStateField.HEALTH) ? player.getHealth() : null,
            fields.contains(PlayerStateField.FOOD) ? player.getFoodData().getFoodLevel() : null,
            fields.contains(PlayerStateField.EXPERIENCE) ? new PlayerState.Experience(player.experienceLevel, player.experienceProgress, player.totalExperience) : null,
            fields.contains(PlayerStateField.EFFECTS) ? effects(player) : null,
            fields.contains(PlayerStateField.INVENTORY) ? slots(player.getInventory().getContainerSize(), player.getInventory()::getItem) : null,
            fields.contains(PlayerStateField.SELECTED_SLOT) ? player.getInventory().selected : null,
            fields.contains(PlayerStateField.OPEN_CONTAINER) ? openContainer(player) : null,
            fields.contains(PlayerStateField.LOOKED_AT) ? lookedAt(player) : null,
            fields.contains(PlayerStateField.NEARBY_ENTITIES) ? nearbyEntities(player) : null
        );
    }

    private static PlayerState.Position position(ServerPlayer player) {
        return new PlayerState.Position(player.getX(), player.getY(), player.getZ(), player.onGround(), player.level().dimension().location().toString());
    }

    private static List<PlayerState.Effect> effects(ServerPlayer player) {
        List<PlayerState.Effect> effects = new ArrayList<>();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            effects.add(new PlayerState.Effect(effect.getEffect().getRegisteredName(), effect.getAmplifier(), effect.getDuration()));
        }
        return effects;
    }

    private static List<PlayerState.Slot> slots(int size, java.util.function.IntFunction<ItemStack> stackAt) {
        List<PlayerState.Slot> slots = new ArrayList<>();
        for (int index = 0; index < size; index++) {
            ItemStack stack = stackAt.apply(index);
            if (!stack.isEmpty()) slots.add(new PlayerState.Slot(index, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount()));
        }
        return slots;
    }

    private static PlayerState.OpenContainer openContainer(ServerPlayer player) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == player.inventoryMenu) return null;
        String type = BuiltInRegistries.MENU.getKey(menu.getType()).toString();
        return new PlayerState.OpenContainer(menu.containerId, type, slots(menu.slots.size(), index -> menu.getSlot(index).getItem()));
    }

    private static PlayerState.LookedAt lookedAt(ServerPlayer player) {
        double range = Math.max(player.blockInteractionRange(), player.entityInteractionRange());
        HitResult block = player.pick(range, 1.0F, false);
        double blockDistance = block.getType() == HitResult.Type.BLOCK ? block.getLocation().distanceTo(player.getEyePosition()) : range;
        EntityHitResult entity = entityInSight(player, range);
        if (entity != null && entity.getLocation().distanceTo(player.getEyePosition()) < blockDistance) {
            return new PlayerState.LookedAt.Entity(entity.getEntity().getId(), BuiltInRegistries.ENTITY_TYPE.getKey(entity.getEntity().getType()).toString(), entity.getLocation().distanceTo(player.getEyePosition()));
        }
        if (block instanceof BlockHitResult hit && block.getType() == HitResult.Type.BLOCK) {
            String name = BuiltInRegistries.BLOCK.getKey(player.level().getBlockState(hit.getBlockPos()).getBlock()).toString();
            return new PlayerState.LookedAt.Block(hit.getBlockPos().getX(), hit.getBlockPos().getY(), hit.getBlockPos().getZ(), name, hit.getDirection().getName());
        }
        return new PlayerState.LookedAt.Nothing();
    }

    private static EntityHitResult entityInSight(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 reach = player.getViewVector(1.0F).scale(range);
        return ProjectileUtil.getEntityHitResult(
            player, eye, eye.add(reach), player.getBoundingBox().expandTowards(reach).inflate(1.0), entity -> !entity.isSpectator() && entity.isPickable(), range * range
        );
    }

    private static List<PlayerState.NearbyEntity> nearbyEntities(ServerPlayer player) {
        return player.level().getEntities(player, player.getBoundingBox().inflate(NEARBY_RADIUS), entity -> true).stream()
            .sorted(Comparator.comparingDouble(player::distanceToSqr))
            .limit(NEARBY_LIMIT)
            .map(entity -> nearby(player, entity))
            .toList();
    }

    private static PlayerState.NearbyEntity nearby(ServerPlayer player, Entity entity) {
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        return new PlayerState.NearbyEntity(entity.getId(), type, entity.getX(), entity.getY(), entity.getZ(), Math.sqrt(player.distanceToSqr(entity)));
    }
}
