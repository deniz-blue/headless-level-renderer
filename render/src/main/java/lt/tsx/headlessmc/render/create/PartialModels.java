package lt.tsx.headlessmc.render.create;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

final class PartialModels {
    static final ModelResourceLocation SHAFT_HALF = block("shaft_half");
    static final ModelResourceLocation SHAFTLESS_COGWHEEL = block("cogwheel_shaftless");
    static final ModelResourceLocation SHAFTLESS_LARGE_COGWHEEL = block("large_cogwheel_shaftless");
    static final ModelResourceLocation COGWHEEL_SHAFT = block("cogwheel_shaft");
    static final ModelResourceLocation FAN_PROPELLER = block("encased_fan/propeller");
    static final ModelResourceLocation MILLSTONE_COG = block("millstone/inner");
    static final ModelResourceLocation PUMP_COG = block("mechanical_pump/cog");
    static final ModelResourceLocation DRILL_HEAD = block("mechanical_drill/head");
    static final ModelResourceLocation PRESS_HEAD = block("mechanical_press/head");
    static final ModelResourceLocation MIXER_POLE = block("mechanical_mixer/pole");
    static final ModelResourceLocation MIXER_HEAD = block("mechanical_mixer/head");
    static final ModelResourceLocation HAND_CRANK_HANDLE = block("hand_crank/handle");
    static final ModelResourceLocation FUNNEL_FLAP = block("funnel/flap");
    static final ModelResourceLocation BELT_FUNNEL_FLAP = block("belt_funnel/flap");
    static final ModelResourceLocation BELT_TUNNEL_FLAP = block("belt_tunnel/flap");
    static final ModelResourceLocation GAUGE_DIAL = block("gauge/dial");
    static final ModelResourceLocation GAUGE_HEAD_SPEED = block("gauge/speedometer/head");
    static final ModelResourceLocation GAUGE_HEAD_STRESS = block("gauge/stressometer/head");
    static final ModelResourceLocation SAW_BLADE_HORIZONTAL_ACTIVE = block("mechanical_saw/blade_horizontal_active");
    static final ModelResourceLocation SAW_BLADE_HORIZONTAL_INACTIVE = block("mechanical_saw/blade_horizontal_inactive");
    static final ModelResourceLocation SAW_BLADE_HORIZONTAL_REVERSED = block("mechanical_saw/blade_horizontal_reversed");
    static final ModelResourceLocation SAW_BLADE_VERTICAL_ACTIVE = block("mechanical_saw/blade_vertical_active");
    static final ModelResourceLocation SAW_BLADE_VERTICAL_INACTIVE = block("mechanical_saw/blade_vertical_inactive");
    static final ModelResourceLocation SAW_BLADE_VERTICAL_REVERSED = block("mechanical_saw/blade_vertical_reversed");
    static final ModelResourceLocation BELT_PULLEY = block("belt_pulley");
    static final ModelResourceLocation BELT_START = block("belt/start");
    static final ModelResourceLocation BELT_MIDDLE = block("belt/middle");
    static final ModelResourceLocation BELT_END = block("belt/end");
    static final ModelResourceLocation BELT_START_BOTTOM = block("belt/start_bottom");
    static final ModelResourceLocation BELT_MIDDLE_BOTTOM = block("belt/middle_bottom");
    static final ModelResourceLocation BELT_END_BOTTOM = block("belt/end_bottom");
    static final ModelResourceLocation BELT_DIAGONAL_START = block("belt/diagonal_start");
    static final ModelResourceLocation BELT_DIAGONAL_MIDDLE = block("belt/diagonal_middle");
    static final ModelResourceLocation BELT_DIAGONAL_END = block("belt/diagonal_end");
    static final ModelResourceLocation GANTRY_COGS = block("gantry_carriage/wheels");
    static final ModelResourceLocation BEARING_TOP = block("bearing/top");
    static final ModelResourceLocation BEARING_TOP_WOODEN = block("bearing/top_wooden");
    static final ModelResourceLocation BLAZE_INERT = block("blaze_burner/blaze/inert");
    static final ModelResourceLocation BLAZE_IDLE = block("blaze_burner/blaze/idle");
    static final ModelResourceLocation BLAZE_ACTIVE = block("blaze_burner/blaze/active");
    static final ModelResourceLocation BLAZE_SUPER = block("blaze_burner/blaze/super");
    static final ModelResourceLocation BLAZE_SUPER_ACTIVE = block("blaze_burner/blaze/super_active");
    static final ModelResourceLocation BLAZE_GOGGLES = block("blaze_burner/goggles");
    static final ModelResourceLocation BLAZE_GOGGLES_SMALL = block("blaze_burner/goggles_small");
    static final ModelResourceLocation BLAZE_FLAME = block("blaze_burner/flame");
    static final ModelResourceLocation BLAZE_RODS = block("blaze_burner/rods_small");
    static final ModelResourceLocation BLAZE_RODS_2 = block("blaze_burner/rods_large");
    static final ModelResourceLocation BLAZE_SUPER_RODS = block("blaze_burner/superheated_rods_small");
    static final ModelResourceLocation BLAZE_SUPER_RODS_2 = block("blaze_burner/superheated_rods_large");
    static final ModelResourceLocation TRAIN_HAT = entity("train_hat");
    static final ModelResourceLocation LOGISTICS_HAT = entity("logistics_hat");

    static final List<ModelResourceLocation> ALL = List.of(
        SHAFT_HALF, SHAFTLESS_COGWHEEL, SHAFTLESS_LARGE_COGWHEEL, COGWHEEL_SHAFT,
        FAN_PROPELLER, MILLSTONE_COG, PUMP_COG, DRILL_HEAD, PRESS_HEAD, MIXER_POLE, MIXER_HEAD, HAND_CRANK_HANDLE, FUNNEL_FLAP, BELT_FUNNEL_FLAP, BELT_TUNNEL_FLAP, GAUGE_DIAL, GAUGE_HEAD_SPEED, GAUGE_HEAD_STRESS,
        SAW_BLADE_HORIZONTAL_ACTIVE, SAW_BLADE_HORIZONTAL_INACTIVE, SAW_BLADE_HORIZONTAL_REVERSED,
        SAW_BLADE_VERTICAL_ACTIVE, SAW_BLADE_VERTICAL_INACTIVE, SAW_BLADE_VERTICAL_REVERSED, BELT_PULLEY, BEARING_TOP, BEARING_TOP_WOODEN, GANTRY_COGS,
        BELT_START, BELT_MIDDLE, BELT_END, BELT_START_BOTTOM, BELT_MIDDLE_BOTTOM, BELT_END_BOTTOM,
        BELT_DIAGONAL_START, BELT_DIAGONAL_MIDDLE, BELT_DIAGONAL_END,
        BLAZE_INERT, BLAZE_IDLE, BLAZE_ACTIVE, BLAZE_SUPER, BLAZE_SUPER_ACTIVE, BLAZE_GOGGLES, BLAZE_GOGGLES_SMALL, BLAZE_FLAME,
        BLAZE_RODS, BLAZE_RODS_2, BLAZE_SUPER_RODS, BLAZE_SUPER_RODS_2, TRAIN_HAT, LOGISTICS_HAT
    );

    private static final Map<BakedModel, BakedModel> WITH_TEXTURE_RENDER_TYPES = new ConcurrentHashMap<>();

    private PartialModels() {
    }

    // NeoForge gives a standalone model the render types of the block state it is drawn with; Create draws its see-through partials cutout whatever their block.
    static BakedModel get(ModelResourceLocation id) {
        return WITH_TEXTURE_RENDER_TYPES.computeIfAbsent(Minecraft.getInstance().getModelManager().getModel(id), PartialModels::withTextureRenderTypes);
    }

    private static BakedModel withTextureRenderTypes(BakedModel model) {
        ChunkRenderTypeSet renderTypes = CreateRenderLayers.renderTypesFromTextures(model);
        return new BakedModelWrapper<>(model) {
            @Override
            public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
                return renderTypes;
            }
        };
    }

    static ResourceLocation create(String path) {
        return ResourceLocation.fromNamespaceAndPath("create", path);
    }

    private static ModelResourceLocation block(String path) {
        return ModelResourceLocation.standalone(create("block/" + path));
    }

    private static ModelResourceLocation entity(String path) {
        return ModelResourceLocation.standalone(create("entity/" + path));
    }
}
