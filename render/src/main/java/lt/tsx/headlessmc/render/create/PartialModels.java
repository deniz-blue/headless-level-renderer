package lt.tsx.headlessmc.render.create;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

final class PartialModels {
    static final ModelResourceLocation SHAFT_HALF = block("shaft_half");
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

    static final List<ModelResourceLocation> ALL = List.of(
        SHAFT_HALF, BELT_PULLEY,
        BELT_START, BELT_MIDDLE, BELT_END, BELT_START_BOTTOM, BELT_MIDDLE_BOTTOM, BELT_END_BOTTOM,
        BELT_DIAGONAL_START, BELT_DIAGONAL_MIDDLE, BELT_DIAGONAL_END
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
}
