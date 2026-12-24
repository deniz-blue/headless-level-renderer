package lt.tsx.hlr.tests.server;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class CopycatsGameTests {
    private static final ResourceLocation COPYCAT_BLOCK = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_block");
    private static final ResourceLocation COPYCAT_BYTE = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_byte");
    private static final String FIRST_PART = "bottom_northwest";
    private static final String SECOND_PART = "bottom_southeast";
    private static final int PICTURE_WIDTH = 96;
    private static final int PICTURE_HEIGHT = 54;
    private static final int MOST_SHADING_DIFFERENCE = 8;

    private CopycatsGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsCopycatsPlusMaterial(GameTestHelper helper) {
        CreateGameTests.assertCopycatMaterialShows(helper, BuiltInRegistries.BLOCK.get(COPYCAT_BLOCK).defaultBlockState());
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureTintsEachCopycatPartByItsMaterial(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(pos.getX() + 0.5, pos.getY() + 2.0, pos.getZ() + 0.5, 0.0F, 90.0F);
        List<List<Block>> materialsOfParts = List.of(
            List.of(Blocks.GRASS_BLOCK, Blocks.GRASS_BLOCK), List.of(Blocks.SPRUCE_LEAVES, Blocks.SPRUCE_LEAVES), List.of(Blocks.GRASS_BLOCK, Blocks.SPRUCE_LEAVES)
        );
        List<AtomicReference<CompletableFuture<Image>>> pictures = materialsOfParts.stream().map(materials -> new AtomicReference<CompletableFuture<Image>>()).toList();
        var sequence = helper.startSequence().thenExecute(() -> level.setDayTime(GameTestSupport.NOON));
        for (int i = 0; i < materialsOfParts.size(); i++) {
            List<Block> materials = materialsOfParts.get(i);
            AtomicReference<CompletableFuture<Image>> picture = pictures.get(i);
            sequence = sequence
                .thenExecute(() -> {
                    level.setBlockAndUpdate(pos, byteWithParts(FIRST_PART, SECOND_PART));
                    GameTestSupport.load(level, pos, saved -> {
                        setMaterial(saved, FIRST_PART, materials.get(0));
                        setMaterial(saved, SECOND_PART, materials.get(1));
                    });
                    picture.set(GameTestSupport.pictureOf(level, pose, PICTURE_WIDTH, PICTURE_HEIGHT));
                })
                .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the copycat byte"));
        }
        sequence
            .thenExecute(() -> {
                Image mixed = pictures.get(2).get().join();
                helper.assertTrue(isGreen(firstPart(mixed)), "the grass part has no tint");
                helper.assertTrue(sameColour(firstPart(mixed), firstPart(pictures.get(0).get().join())), "the grass part takes the colour of the leaves part");
                helper.assertTrue(sameColour(secondPart(mixed), secondPart(pictures.get(1).get().join())), "the leaves part takes the colour of the grass part");
            })
            .thenSucceed();
    }

    private static BlockState byteWithParts(String... parts) {
        BlockState state = BuiltInRegistries.BLOCK.get(COPYCAT_BYTE).defaultBlockState();
        for (String part : parts) state = state.setValue((BooleanProperty) state.getBlock().getStateDefinition().getProperty(part), true);
        return state;
    }

    private static void setMaterial(CompoundTag saved, String part, Block material) {
        CompoundTag parts = saved.getCompound("material_data");
        CompoundTag data = parts.getCompound(part);
        data.put("material", NbtUtils.writeBlockState(material.defaultBlockState()));
        parts.put(part, data);
        saved.put("material_data", parts);
    }

    private static int[] firstPart(Image image) {
        return meanColour(image, PICTURE_WIDTH / 2 + 6, PICTURE_HEIGHT / 2 + 6);
    }

    private static int[] secondPart(Image image) {
        return meanColour(image, PICTURE_WIDTH / 2 - 6, PICTURE_HEIGHT / 2 - 6);
    }

    private static int[] meanColour(Image image, int x, int y) {
        int[] sum = new int[3];
        for (int row = y - 4; row < y + 4; row++) {
            for (int column = x - 4; column < x + 4; column++) {
                for (int channel = 0; channel < 3; channel++) sum[channel] += image.rgba()[(row * PICTURE_WIDTH + column) * 4 + channel] & 0xFF;
            }
        }
        for (int channel = 0; channel < 3; channel++) sum[channel] /= 64;
        return sum;
    }

    private static boolean isGreen(int[] colour) {
        return colour[1] > colour[0] + MOST_SHADING_DIFFERENCE && colour[1] > colour[2] + MOST_SHADING_DIFFERENCE;
    }

    private static boolean sameColour(int[] first, int[] second) {
        for (int channel = 0; channel < 3; channel++) {
            if (Math.abs(first[channel] - second[channel]) > MOST_SHADING_DIFFERENCE) return false;
        }
        return true;
    }
}
