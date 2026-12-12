package lt.tsx.hlr.tests.server;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class CreateGameTests {
    private static final ResourceLocation COGWHEEL = ResourceLocation.fromNamespaceAndPath("create", "cogwheel");
    private static final ResourceLocation CREATIVE_MOTOR = ResourceLocation.fromNamespaceAndPath("create", "creative_motor");
    private static final ResourceLocation MECHANICAL_BEARING = ResourceLocation.fromNamespaceAndPath("create", "mechanical_bearing");
    private static final int NETHER_FLOOR_Y = 100;
    private static final int PICTURE_WIDTH = 96;
    private static final int PICTURE_HEIGHT = 54;
    private static final int MINIMUM_RED_PIXELS_OF_TURNED_BLOCK = 50;

    private CreateGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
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

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void turningBearingContraptionIsDrawn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos motor = helper.absolutePos(new BlockPos(2, GameTestSupport.FLOOR_LAYER + 1, 2));
        BlockPos turned = motor.above(2);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                level.setBlockAndUpdate(turned, Blocks.RED_CONCRETE.defaultBlockState());
                level.setBlockAndUpdate(turned.above(), Blocks.LANTERN.defaultBlockState());
                level.setBlockAndUpdate(motor.above(), facingUp(MECHANICAL_BEARING));
                level.setBlockAndUpdate(motor, facingUp(CREATIVE_MOTOR));
            })
            .thenWaitUntil(() -> helper.assertTrue(level.getBlockState(turned).isAir(), "the bearing has not taken the block into a contraption"))
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, new CameraPose(turned.getX() + 0.5, turned.getY() + 4, turned.getZ() + 0.5, 0.0F, 90.0F), PICTURE_WIDTH, PICTURE_HEIGHT)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the contraption"))
            .thenExecute(() -> {
                int redPixels = redPixels(picture.get().join());
                helper.assertTrue(redPixels >= MINIMUM_RED_PIXELS_OF_TURNED_BLOCK, "the contraption is not drawn: " + redPixels + " red pixels");
            })
            .thenSucceed();
    }

    private static int redPixels(Image image) {
        byte[] rgba = image.rgba();
        int red = 0;
        for (int pixel = 0; pixel < rgba.length; pixel += 4) {
            if ((rgba[pixel] & 0xFF) > 2 * (rgba[pixel + 1] & 0xFF) && (rgba[pixel] & 0xFF) > 2 * (rgba[pixel + 2] & 0xFF)) red++;
        }
        return red;
    }

    private static BlockState facingUp(ResourceLocation block) {
        return BuiltInRegistries.BLOCK.get(block).defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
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
