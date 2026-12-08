package lt.tsx.headlessmc.tests.server;

import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.render.CameraPose;
import lt.tsx.headlessmc.render.Image;
import lt.tsx.headlessmc.server.HeadlessMcServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class CreateGameTests {
    private static final ResourceLocation COGWHEEL = ResourceLocation.fromNamespaceAndPath("create", "cogwheel");
    private static final int NETHER_FLOOR_Y = 100;
    private static final int PICTURE_WIDTH = 96;
    private static final int PICTURE_HEIGHT = 54;

    private CreateGameTests() {
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void netherShadeAfterOverworldPicture(GameTestHelper helper) {
        BlockState cogwheel = BuiltInRegistries.BLOCK.get(COGWHEEL).defaultBlockState();
        BlockPos overworldCog = helper.absolutePos(new BlockPos(2, GameTestSupport.FLOOR_LAYER + 1, 4));
        helper.getLevel().setBlockAndUpdate(overworldCog, cogwheel);
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos netherCog = new BlockPos(overworldCog.getX(), NETHER_FLOOR_Y + 1, overworldCog.getZ());
        for (BlockPos pos : BlockPos.betweenClosed(netherCog.offset(-3, -1, -3), netherCog.offset(3, 3, 3))) {
            nether.setBlockAndUpdate(pos, pos.getY() == NETHER_FLOOR_Y ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        nether.setBlockAndUpdate(netherCog, cogwheel);
        MinecraftServer server = helper.getLevel().getServer();
        CompletableFuture<Void> compared = pictureOfCog(nether, netherCog)
            .thenComposeAsync(first -> pictureOfCog(nether, netherCog), server)
            .thenComposeAsync(afterNether -> pictureOfCog(helper.getLevel(), overworldCog)
                .thenComposeAsync(overworld -> pictureOfCog(nether, netherCog), server)
                .thenAccept(afterOverworld -> {
                    int differing = differingBytes(afterNether, afterOverworld);
                    if (differing > 0) throw new IllegalStateException(differing + " bytes of the nether picture changed after an overworld picture");
                }), server);
        helper.startSequence()
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, compared, "nether pictures"))
            .thenSucceed();
    }

    private static CompletableFuture<Image> pictureOfCog(ServerLevel level, BlockPos cog) {
        CameraPose pose = new CameraPose(cog.getX() + 0.5, cog.getY() + 1.6, cog.getZ() - 1.5, 0.0F, 40.0F);
        return GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT);
    }

    private static int differingBytes(Image first, Image second) {
        int differing = 0;
        for (int i = 0; i < first.rgba().length; i++) if (first.rgba()[i] != second.rgba()[i]) differing++;
        return differing;
    }
}
