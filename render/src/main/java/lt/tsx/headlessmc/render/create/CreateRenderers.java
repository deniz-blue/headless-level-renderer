package lt.tsx.headlessmc.render.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.ClockworkBearingBlockEntity;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.bearing.WindmillBearingBlockEntity;
import com.simibubi.create.content.contraptions.gantry.GantryCarriageBlockEntity;
import com.simibubi.create.content.logistics.funnel.FunnelBlockEntity;
import com.simibubi.create.content.logistics.tunnel.BeltTunnelBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.crank.ValveHandleBlockEntity;
import com.simibubi.create.content.kinetics.gauge.GaugeBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

final class CreateRenderers {
    private static final List<String> CONTRAPTION_ENTITIES = List.of("contraption", "stationary_contraption", "gantry_contraption", "carriage_contraption");

    private CreateRenderers() {
    }

    @SuppressWarnings("unchecked")
    static Set<Block> register() {
        Map<Block, KineticPartRenderer.Part> kineticParts = new HashMap<>(Map.ofEntries(
            Map.entry(block("shaft"), KineticPartRenderer.Part.WHOLE_MODEL),
            Map.entry(block("cogwheel"), KineticPartRenderer.Part.WHOLE_MODEL),
            Map.entry(block("large_cogwheel"), KineticPartRenderer.Part.LARGE_COGWHEEL),
            Map.entry(block("gantry_shaft"), KineticPartRenderer.Part.WHOLE_MODEL),
            Map.entry(block("turntable"), KineticPartRenderer.Part.WHOLE_MODEL),
            Map.entry(block("powered_shaft"), KineticPartRenderer.Part.WHOLE_MODEL),
            Map.entry(block("crushing_wheel"), KineticPartRenderer.Part.WHOLE_MODEL),
            Map.entry(block("andesite_encased_shaft"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("brass_encased_shaft"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("metal_girder_encased_shaft"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("encased_chain_drive"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("adjustable_chain_gearshift"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("mechanical_press"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("millstone"), KineticPartRenderer.Part.MILLSTONE_COG),
            Map.entry(block("mechanical_pump"), KineticPartRenderer.Part.PUMP_COG),
            Map.entry(block("mechanical_drill"), KineticPartRenderer.Part.DRILL_HEAD),
            Map.entry(block("mechanical_piston"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("sticky_mechanical_piston"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("gantry_carriage"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("creative_motor"), KineticPartRenderer.Part.SHAFT_HALF_FACING),
            Map.entry(block("mechanical_bearing"), KineticPartRenderer.Part.SHAFT_HALF_FACING_AWAY),
            Map.entry(block("windmill_bearing"), KineticPartRenderer.Part.SHAFT_HALF_FACING_AWAY),
            Map.entry(block("clockwork_bearing"), KineticPartRenderer.Part.SHAFT_HALF_FACING_AWAY),
            Map.entry(block("rotation_speed_controller"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("hand_crank"), KineticPartRenderer.Part.WHOLE_MODEL),
            Map.entry(block("speedometer"), KineticPartRenderer.Part.SHAFT),
            Map.entry(block("stressometer"), KineticPartRenderer.Part.SHAFT)
        ));
        List<Block> valveHandles = Stream.concat(Stream.of("copper"), Arrays.stream(DyeColor.values()).map(DyeColor::getName))
            .map(name -> block(name + "_valve_handle"))
            .toList();
        valveHandles.forEach(valveHandle -> kineticParts.put(valveHandle, KineticPartRenderer.Part.WHOLE_MODEL));
        KineticPartRenderer kinetic = new KineticPartRenderer(kineticParts, block("shaft"));
        kineticParts.keySet().forEach(block -> register(block, KineticBlockEntity.class, kinetic));
        register(block("mechanical_bearing"), MechanicalBearingBlockEntity.class, new BearingRenderer<>(kinetic));
        register(block("windmill_bearing"), WindmillBearingBlockEntity.class, new BearingRenderer<>(kinetic));
        register(block("clockwork_bearing"), ClockworkBearingBlockEntity.class, new BearingRenderer<>(kinetic));
        register(block("hand_crank"), HandCrankBlockEntity.class, new HandCrankRenderer(kinetic));
        register(block("mechanical_saw"), KineticBlockEntity.class, new SawRenderer(kinetic));
        register(block("gantry_carriage"), GantryCarriageBlockEntity.class, new GantryCarriageRenderer(kinetic));
        ShaftHalvesRenderer shaftHalves = new ShaftHalvesRenderer();
        List.of("gearbox", "clutch", "gearshift", "sequenced_gearshift").forEach(name -> register(block(name), KineticBlockEntity.class, shaftHalves));
        EncasedCogRenderer encasedCog = new EncasedCogRenderer();
        List.of("andesite_encased_cogwheel", "brass_encased_cogwheel", "andesite_encased_large_cogwheel", "brass_encased_large_cogwheel")
            .forEach(name -> register(block(name), KineticBlockEntity.class, encasedCog));
        register(block("encased_fan"), KineticBlockEntity.class, new EncasedFanRenderer());
        register(block("mechanical_press"), MechanicalPressBlockEntity.class, new PressRenderer(kinetic));
        register(block("mechanical_mixer"), MechanicalMixerBlockEntity.class, new MixerRenderer());
        register(block("belt"), BeltBlockEntity.class, new BeltRenderer());
        register(block("blaze_burner"), BlazeBurnerBlockEntity.class, new BlazeBurnerRenderer());
        ValveHandleRenderer valveHandle = new ValveHandleRenderer(kinetic);
        valveHandles.forEach(block -> register(block, ValveHandleBlockEntity.class, valveHandle));
        GaugeRenderer gauge = new GaugeRenderer(kinetic);
        List.of("speedometer", "stressometer").forEach(name -> register(block(name), GaugeBlockEntity.class, gauge));
        FunnelRenderer funnel = new FunnelRenderer();
        List.of("andesite_funnel", "brass_funnel", "andesite_belt_funnel", "brass_belt_funnel").forEach(name -> register(block(name), FunnelBlockEntity.class, funnel));
        TunnelRenderer tunnel = new TunnelRenderer();
        List.of("andesite_tunnel", "brass_tunnel").forEach(name -> register(block(name), BeltTunnelBlockEntity.class, tunnel));
        for (String contraption : CONTRAPTION_ENTITIES) {
            EntityRenderers.register((EntityType<AbstractContraptionEntity>) BuiltInRegistries.ENTITY_TYPE.get(PartialModels.create(contraption)), ContraptionRenderer::new);
        }
        return kineticParts.entrySet().stream()
            .filter(entry -> entry.getValue().replacesBlockModel)
            .map(Map.Entry::getKey)
            .collect(Collectors.toUnmodifiableSet());
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> void register(Block block, Class<T> blockEntity, BlockEntityRenderer<T> renderer) {
        BlockState state = block.defaultBlockState();
        for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            if (type.isValid(state)) BlockEntityRenderers.register((BlockEntityType<T>) type, context -> renderer);
        }
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(PartialModels.create(path));
    }
}
