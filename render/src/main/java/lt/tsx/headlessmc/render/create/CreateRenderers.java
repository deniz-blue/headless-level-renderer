package lt.tsx.headlessmc.render.create;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

final class CreateRenderers {
    private CreateRenderers() {
    }

    static Set<Block> register() {
        Map<Block, KineticPartRenderer.Part> kineticParts = Map.of(
            block("shaft"), KineticPartRenderer.Part.WHOLE_MODEL,
            block("cogwheel"), KineticPartRenderer.Part.WHOLE_MODEL,
            block("large_cogwheel"), KineticPartRenderer.Part.WHOLE_MODEL,
            block("andesite_encased_shaft"), KineticPartRenderer.Part.SHAFT,
            block("brass_encased_shaft"), KineticPartRenderer.Part.SHAFT,
            block("creative_motor"), KineticPartRenderer.Part.SHAFT_HALF_FACING,
            block("mechanical_bearing"), KineticPartRenderer.Part.SHAFT_HALF_FACING_AWAY
        );
        KineticPartRenderer kinetic = new KineticPartRenderer(kineticParts, block("shaft"), block("large_cogwheel"));
        BeltRenderer belt = new BeltRenderer();
        BlazeBurnerRenderer blazeBurner = new BlazeBurnerRenderer();
        for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            if (kineticParts.keySet().stream().anyMatch(block -> type.isValid(block.defaultBlockState()))) {
                register(type, KineticBlockEntity.class, kinetic);
            } else if (type.isValid(block("belt").defaultBlockState())) {
                register(type, BeltBlockEntity.class, belt);
            } else if (type.isValid(block("blaze_burner").defaultBlockState())) {
                register(type, BlazeBurnerBlockEntity.class, blazeBurner);
            }
        }
        return kineticParts.entrySet().stream()
            .filter(entry -> entry.getValue() == KineticPartRenderer.Part.WHOLE_MODEL)
            .map(Map.Entry::getKey)
            .collect(Collectors.toUnmodifiableSet());
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> void register(BlockEntityType<?> type, Class<T> blockEntity, BlockEntityRenderer<T> renderer) {
        BlockEntityRenderers.register((BlockEntityType<T>) type, context -> renderer);
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(PartialModels.create(path));
    }
}
