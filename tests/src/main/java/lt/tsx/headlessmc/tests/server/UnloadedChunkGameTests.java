package lt.tsx.headlessmc.tests.server;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.render.CameraPose;
import lt.tsx.headlessmc.render.Picture;
import lt.tsx.headlessmc.server.HeadlessMcServer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class UnloadedChunkGameTests {
    private static final BlockPos NEVER_VISITED = new BlockPos(300_008, 100, 300_008);
    private static final BlockPos SAVED_PLATFORM = new BlockPos(200_008, 100, 200_008);
    private static final int WIDTH = 64;
    private static final int HEIGHT = 36;
    private static final int NOON = 6000;

    private UnloadedChunkGameTests() {
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void pictureOfNeverGeneratedChunksGeneratesNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        AtomicReference<CompletableFuture<Image>> image = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> image.set(GameTestSupport.pictureOf(level, lookingDown(NEVER_VISITED))))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, image.get(), "picture of never generated chunks"))
            .thenIdle(40)
            .thenExecute(() -> {
                assertNotLoaded(helper, new ChunkPos(NEVER_VISITED));
                Path world = level.getServer().getWorldPath(LevelResource.ROOT);
                String region = "r." + new ChunkPos(NEVER_VISITED).getRegionX() + "." + new ChunkPos(NEVER_VISITED).getRegionZ() + ".mca";
                helper.assertFalse(Files.exists(world.resolve("region").resolve(region)), "the picture created a region file");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void pictureReadsSavedChunkWithoutLoadingIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(SAVED_PLATFORM);
        AtomicReference<CompletableFuture<Image>> loaded = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> saved = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> buildPlatform(level, chunk))
            .thenIdle(20)
            .thenExecute(() -> {
                level.setDayTime(NOON);
                loaded.set(GameTestSupport.pictureOf(level, lookingDown(SAVED_PLATFORM)));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, loaded.get(), "picture of the loaded chunk"))
            .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, false))
            .thenWaitUntil(() -> assertNotLoaded(helper, chunk))
            .thenIdle(40)
            .thenExecute(() -> {
                level.setDayTime(NOON);
                saved.set(GameTestSupport.pictureOf(level, lookingDown(SAVED_PLATFORM)));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, saved.get(), "picture of the saved chunk"))
            .thenExecute(() -> {
                assertNotLoaded(helper, chunk);
                assertShowsRedPlatform(helper, saved.get().join());
                int differing = differingPixels(loaded.get().join(), saved.get().join());
                helper.assertTrue(differing <= 4, differing + " pixels differ between the loaded and the saved chunk");
            })
            .thenSucceed();
    }

    private static void buildPlatform(ServerLevel level, ChunkPos chunk) {
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunk(chunk.x, chunk.z);
        for (BlockPos pos : BlockPos.betweenClosed(chunk.getMinBlockX(), SAVED_PLATFORM.getY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), SAVED_PLATFORM.getY(), chunk.getMaxBlockZ())) {
            level.setBlockAndUpdate(pos, Blocks.RED_CONCRETE.defaultBlockState());
        }
        level.setBlockAndUpdate(SAVED_PLATFORM.offset(-3, 1, 0), Blocks.CHEST.defaultBlockState());
        ArmorStand stand = new ArmorStand(level, SAVED_PLATFORM.getX() + 3.5, SAVED_PLATFORM.getY() + 1, SAVED_PLATFORM.getZ() + 0.5);
        level.addFreshEntity(stand);
    }

    private static Picture lookingDown(BlockPos floor) {
        CameraPose camera = new CameraPose(floor.getX() + 0.5, floor.getY() + 6, floor.getZ() + 0.5, 0.0F, 90.0F);
        return new Picture(Optional.of(camera), WIDTH, HEIGHT, Optional.empty());
    }

    private static void assertNotLoaded(GameTestHelper helper, ChunkPos chunk) {
        ServerLevel level = helper.getLevel();
        helper.assertTrue(level.getChunkSource().chunkMap.getVisibleChunkIfPresent(chunk.toLong()) == null, "chunk " + chunk + " is loaded");
        helper.assertFalse(level.areEntitiesLoaded(chunk.toLong()), "entities of chunk " + chunk + " are loaded");
    }

    private static void assertShowsRedPlatform(GameTestHelper helper, Image image) {
        int centre = (HEIGHT / 2 * WIDTH + WIDTH / 2) * 4;
        byte[] rgba = image.rgba();
        helper.assertTrue((rgba[centre] & 0xFF) > 2 * (rgba[centre + 1] & 0xFF), "the saved platform is not drawn");
    }

    private static int differingPixels(Image first, Image second) {
        byte[] a = first.rgba();
        byte[] b = second.rgba();
        int differing = 0;
        for (int pixel = 0; pixel < a.length; pixel += 4) {
            for (int channel = pixel; channel < pixel + 3; channel++) {
                if (Math.abs((a[channel] & 0xFF) - (b[channel] & 0xFF)) > 16) {
                    differing++;
                    break;
                }
            }
        }
        return differing;
    }
}
