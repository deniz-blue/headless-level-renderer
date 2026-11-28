package lt.tsx.headlessmc.render.create;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

final class PartialModels {
    static final ModelResourceLocation SHAFT_HALF = block("shaft_half");
    static final ModelResourceLocation SHAFTLESS_COGWHEEL = block("cogwheel_shaftless");
    static final ModelResourceLocation SHAFTLESS_LARGE_COGWHEEL = block("large_cogwheel_shaftless");
    static final ModelResourceLocation FAN_PROPELLER = block("encased_fan/propeller");
    static final ModelResourceLocation MILLSTONE_COG = block("millstone/inner");
    static final ModelResourceLocation PUMP_COG = block("mechanical_pump/cog");
    static final ModelResourceLocation DRILL_HEAD = block("mechanical_drill/head");
    static final ModelResourceLocation PRESS_HEAD = block("mechanical_press/head");
    static final ModelResourceLocation MIXER_POLE = block("mechanical_mixer/pole");
    static final ModelResourceLocation MIXER_HEAD = block("mechanical_mixer/head");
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
        SHAFT_HALF, SHAFTLESS_COGWHEEL, SHAFTLESS_LARGE_COGWHEEL,
        FAN_PROPELLER, MILLSTONE_COG, PUMP_COG, DRILL_HEAD, PRESS_HEAD, MIXER_POLE, MIXER_HEAD, BELT_PULLEY, BEARING_TOP, BEARING_TOP_WOODEN, GANTRY_COGS,
        BELT_START, BELT_MIDDLE, BELT_END, BELT_START_BOTTOM, BELT_MIDDLE_BOTTOM, BELT_END_BOTTOM,
        BELT_DIAGONAL_START, BELT_DIAGONAL_MIDDLE, BELT_DIAGONAL_END,
        BLAZE_INERT, BLAZE_IDLE, BLAZE_ACTIVE, BLAZE_SUPER, BLAZE_SUPER_ACTIVE, BLAZE_GOGGLES, BLAZE_GOGGLES_SMALL, BLAZE_FLAME,
        BLAZE_RODS, BLAZE_RODS_2, BLAZE_SUPER_RODS, BLAZE_SUPER_RODS_2, TRAIN_HAT, LOGISTICS_HAT
    );

    private PartialModels() {
    }

    static BakedModel get(ModelResourceLocation id) {
        return Minecraft.getInstance().getModelManager().getModel(id);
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
