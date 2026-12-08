package lt.tsx.headlessmc.render;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import org.slf4j.Logger;

final class SavedEntities {
    private static final Logger LOGGER = LogUtils.getLogger();

    private SavedEntities() {
    }

    static List<Entity> create(ServerLevel level, List<CompoundTag> saved) {
        List<Entity> entities = new ArrayList<>();
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(LOGGER)) {
            for (CompoundTag tag : saved) addWithPassengers(level, TagValueInput.create(problems, level.registryAccess(), tag), entities);
        }
        return entities;
    }

    // EntityType.loadEntityRecursive mounts the passengers, which sends game events into the level.
    private static void addWithPassengers(ServerLevel level, ValueInput saved, List<Entity> entities) {
        try {
            EntityType.by(saved).flatMap(type -> EntityType.create(type, saved, level, EntitySpawnReason.LOAD)).ifPresent(entity -> {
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
            LOGGER.error("Reading a saved {} failed; the view leaves it out", saved.getStringOr("id", "[unknown]"), e);
        }
        for (ValueInput passenger : saved.childrenListOrEmpty("Passengers")) addWithPassengers(level, passenger, entities);
    }
}
