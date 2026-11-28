package lt.tsx.headlessmc.tests.server;

import java.util.List;
import java.util.Random;
import lt.tsx.headlessmc.server.HeadlessMcServer;
import lt.tsx.headlessmc.tests.ViewMeasurement;
import cpw.mods.modlauncher.Launcher;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = HeadlessMcServer.MOD_ID, value = {Dist.DEDICATED_SERVER, Dist.CLIENT})
public final class ViewMeasurementOnServer {
    private static final String PLACEMENTS_PROPERTY = "headlessmc.placeBlocksAroundSpawn";
    private static final int TICKS_BETWEEN_PLACEMENTS = 7;
    private static final int PLACEMENT_RADIUS = 20;
    private static final List<BlockState> PLACED = List.of(
        Blocks.GLOWSTONE.defaultBlockState(), Blocks.GLASS.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.WATER.defaultBlockState()
    );
    private static final Random RANDOM = new Random(1);
    private static ViewMeasurement measurement;
    private static boolean measured;

    private ViewMeasurementOnServer() {
    }

    @SubscribeEvent
    public static void afterTick(ServerTickEvent.Post event) {
        if (!onDedicatedServer()) return;
        ServerLevel level = event.getServer().overworld();
        if (Boolean.getBoolean(PLACEMENTS_PROPERTY) && event.getServer().getTickCount() % TICKS_BETWEEN_PLACEMENTS == 0) placeBlock(level);
        if (!measured) {
            measured = true;
            if (ViewMeasurement.isAsked()) measurement = ViewMeasurement.start("server", level);
        }
        if (measurement != null && !measurement.tick()) measurement = null;
    }

    private static void placeBlock(ServerLevel level) {
        BlockPos spawn = level.getSharedSpawnPos();
        int x = spawn.getX() + RANDOM.nextInt(-PLACEMENT_RADIUS, PLACEMENT_RADIUS + 1);
        int z = spawn.getZ() + RANDOM.nextInt(-PLACEMENT_RADIUS, PLACEMENT_RADIUS + 1);
        BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        level.setBlock(top.above(RANDOM.nextInt(4)), PLACED.get(RANDOM.nextInt(PLACED.size())), Block.UPDATE_ALL);
    }

    private static boolean onDedicatedServer() {
        return Launcher.INSTANCE.environment().findLaunchHandler(FMLLoader.launcherHandlerName())
            .map(handler -> ((CommonLaunchHandler) handler).getDist().isDedicatedServer())
            .orElse(false);
    }
}
