package lt.tsx.hlr.tests.server;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class CreateGameTests {
    private static final ResourceLocation COGWHEEL = ResourceLocation.fromNamespaceAndPath("create", "cogwheel");
    private static final ResourceLocation CREATIVE_MOTOR = ResourceLocation.fromNamespaceAndPath("create", "creative_motor");
    private static final ResourceLocation MECHANICAL_BEARING = ResourceLocation.fromNamespaceAndPath("create", "mechanical_bearing");
    private static final ResourceLocation ITEM_VAULT = ResourceLocation.fromNamespaceAndPath("create", "item_vault");
    private static final ResourceLocation COPYCAT_PANEL = ResourceLocation.fromNamespaceAndPath("create", "copycat_panel");
    private static final ResourceLocation CREATIVE_FLUID_TANK = ResourceLocation.fromNamespaceAndPath("create", "creative_fluid_tank");
    private static final ResourceLocation PACKAGE_FROGPORT = ResourceLocation.fromNamespaceAndPath("create", "package_frogport");
    private static final int NETHER_FLOOR_Y = 100;
    private static final int PICTURE_WIDTH = 96;
    private static final int PICTURE_HEIGHT = 54;
    private static final int MINIMUM_RED_PIXELS_OF_TURNED_BLOCK = 50;
    private static final int MINIMUM_RED_PIXELS_OF_COPYCAT = 50;
    private static final int MINIMUM_RED_PIXELS_OF_LAVA = 50;
    private static final ResourceLocation MECHANICAL_PUMP = ResourceLocation.fromNamespaceAndPath("create", "mechanical_pump");
    private static final ResourceLocation FLUID_TANK = ResourceLocation.fromNamespaceAndPath("create", "fluid_tank");
    private static final BlockPos PUMP_AT_EAST_EDGE = new BlockPos(910_015, 150, 8);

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

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void pictureOfPumpFacingAnUnloadedChunkLoadsNoChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(PUMP_AT_EAST_EDGE);
        ChunkPos faced = new ChunkPos(PUMP_AT_EAST_EDGE.east());
        CameraPose pose = new CameraPose(PUMP_AT_EAST_EDGE.getX() + 0.5, PUMP_AT_EAST_EDGE.getY() + 3, PUMP_AT_EAST_EDGE.getZ() + 0.5, 0.0F, 90.0F);
        List<ChunkPos> loaded = new ArrayList<>();
        Consumer<ChunkEvent.Load> recordLoad = event -> {
            if (event.getLevel() == level && (event.getChunk().getPos().equals(chunk) || event.getChunk().getPos().equals(faced))) loaded.add(event.getChunk().getPos());
        };
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setChunkForced(chunk.x, chunk.z, true);
                level.getChunk(chunk.x, chunk.z);
                level.getChunk(faced.x, faced.z);
                level.setBlockAndUpdate(PUMP_AT_EAST_EDGE.east(), BuiltInRegistries.BLOCK.get(FLUID_TANK).defaultBlockState());
                level.setBlockAndUpdate(PUMP_AT_EAST_EDGE, BuiltInRegistries.BLOCK.get(MECHANICAL_PUMP).defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
            })
            .thenIdle(20)
            .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, false))
            .thenWaitUntil(() -> {
                GameTestSupport.assertNotLoaded(helper, chunk);
                GameTestSupport.assertNotLoaded(helper, faced);
            })
            .thenExecute(() -> {
                NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, recordLoad);
                picture.set(GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the pump"))
            .thenExecute(() -> {
                NeoForge.EVENT_BUS.unregister(recordLoad);
                helper.assertTrue(loaded.isEmpty(), "the picture loaded " + loaded);
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureConnectsLargeVault(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos first = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        BlockPos middle = first.offset(1, 1, 0);
        CameraPose pose = new CameraPose(middle.getX() + 0.5, middle.getY() + 0.5, middle.getZ() - 1.5, 0.0F, 0.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                BlockState vault = BuiltInRegistries.BLOCK.get(ITEM_VAULT).defaultBlockState();
                for (BlockPos pos : BlockPos.betweenClosed(first, first.offset(2, 2, 2))) level.setBlockAndUpdate(pos, vault);
            })
            .thenWaitUntil(() -> helper.assertTrue(isLargeVault(level.getBlockState(middle)), "the vault blocks have not joined into a large vault"))
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the vault"))
            .thenExecute(() -> helper.assertFalse(hasBlackPixel(picture.get().join()), "the large vault is drawn black"))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsCopycatMaterial(GameTestHelper helper) {
        assertCopycatMaterialShows(helper, facingUp(COPYCAT_PANEL));
    }

    static void assertCopycatMaterialShows(GameTestHelper helper, BlockState state) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(pos.getX() + 0.5, pos.getY() + 2.0, pos.getZ() + 0.5, 0.0F, 90.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                level.setBlockAndUpdate(pos, state);
                GameTestSupport.load(level, pos, saved -> {
                    saved.put("Material", NbtUtils.writeBlockState(Blocks.RED_CONCRETE.defaultBlockState()));
                    saved.put("Item", new ItemStack(Blocks.RED_CONCRETE).save(level.registryAccess()));
                });
                picture.set(GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the copycat"))
            .thenExecute(() -> {
                int redPixels = redPixels(picture.get().join());
                helper.assertTrue(redPixels >= MINIMUM_RED_PIXELS_OF_COPYCAT, "the copycat is drawn without its material: " + redPixels + " red pixels");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsFluidInTank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() - 1.0, 0.0F, 0.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                level.setBlockAndUpdate(pos, BuiltInRegistries.BLOCK.get(CREATIVE_FLUID_TANK).defaultBlockState());
                CompoundTag lava = new CompoundTag();
                lava.putString("id", "minecraft:lava");
                lava.putInt("amount", 1000);
                CompoundTag content = new CompoundTag();
                content.put("Fluid", lava);
                GameTestSupport.load(level, pos, saved -> saved.put("TankContent", content));
                picture.set(GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the tank"))
            .thenExecute(() -> {
                int redPixels = redPixels(picture.get().join());
                helper.assertTrue(redPixels >= MINIMUM_RED_PIXELS_OF_LAVA, "the tank is drawn without its lava: " + redPixels + " red pixels");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsAddressedFrogport(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(pos.getX() + 0.5, pos.getY() + 2.0, pos.getZ() + 0.5, 0.0F, 90.0F);
        AtomicReference<CompletableFuture<Image>> unaddressed = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> addressed = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                level.setBlockAndUpdate(pos, BuiltInRegistries.BLOCK.get(PACKAGE_FROGPORT).defaultBlockState());
                unaddressed.set(GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, unaddressed.get(), "picture of the frogport"))
            .thenExecute(() -> {
                GameTestSupport.load(level, pos, saved -> saved.putString("AddressFilter", "home"));
                addressed.set(GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, addressed.get(), "picture of the addressed frogport"))
            .thenExecute(() -> {
                int differing = differingBytes(unaddressed.get().join(), addressed.get().join());
                helper.assertTrue(differing == 0, "an address changes " + differing + " bytes of the frogport");
            })
            .thenSucceed();
    }

    private static boolean isLargeVault(BlockState state) {
        return state.getBlock().getStateDefinition().getProperty("large") instanceof BooleanProperty large && state.hasProperty(large) && state.getValue(large);
    }

    private static boolean hasBlackPixel(Image image) {
        byte[] rgba = image.rgba();
        for (int pixel = 0; pixel < rgba.length; pixel += 4) {
            if (rgba[pixel] == 0 && rgba[pixel + 1] == 0 && rgba[pixel + 2] == 0) return true;
        }
        return false;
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
