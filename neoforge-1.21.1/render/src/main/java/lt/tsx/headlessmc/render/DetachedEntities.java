package lt.tsx.headlessmc.render;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;

final class DetachedEntities {
    private static final Logger LOGGER = LogUtils.getLogger();

    private DetachedEntities() {
    }

    static List<Entity> create(ServerLevel level, List<CompoundTag> saved) {
        List<Entity> entities = new ArrayList<>();
        for (CompoundTag tag : saved) addWithPassengers(level, tag, entities);
        return entities;
    }

    // EntityType.loadEntityRecursive mounts the passengers, which sends game events into the level.
    private static void addWithPassengers(ServerLevel level, CompoundTag tag, List<Entity> entities) {
        try {
            EntityType.create(tag, level).ifPresent(entity -> {
                entity.setOldPosAndRot();
                if (entity instanceof LivingEntity living) {
                    // ArmorStand.setYBodyRot, which Entity.load calls, leaves yBodyRot at zero until the first tick.
                    living.yBodyRot = living.getYRot();
                    living.yBodyRotO = living.yBodyRot;
                    living.yHeadRotO = living.yHeadRot;
                }
                entities.add(entity);
            });
        } catch (RuntimeException e) {
            LOGGER.error("Reading a saved {} failed; the view leaves it out", tag.getString("id"), e);
        }
        ListTag passengers = tag.getList("Passengers", Tag.TAG_COMPOUND);
        for (int i = 0; i < passengers.size(); i++) addWithPassengers(level, passengers.getCompound(i), entities);
    }
}
