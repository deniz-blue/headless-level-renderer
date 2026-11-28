package lt.tsx.headlessmc.render.create;

import java.util.Set;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

public final class CreateOnServerViews {
    private static volatile Set<Block> blocksLeftOutOfSections = Set.of();

    private CreateOnServerViews() {
    }

    public static void requestPartialModels(ModelEvent.RegisterAdditional event) {
        PartialModels.ALL.forEach(event::register);
    }

    public static void registerRenderers() {
        blocksLeftOutOfSections = CreateRenderers.register();
    }

    public static void assignRenderLayers() {
        CreateRenderLayers.assignFromTextures();
    }

    public static boolean leftOutOfSections(BlockState state) {
        return blocksLeftOutOfSections.contains(state.getBlock());
    }
}
