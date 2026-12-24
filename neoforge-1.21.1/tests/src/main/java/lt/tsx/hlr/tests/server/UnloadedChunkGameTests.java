package lt.tsx.hlr.tests.server;

import com.mojang.blaze3d.vertex.PoseStack;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.FrameStatistics;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.api.LevelCamera;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.LevelViewOptions;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import lt.tsx.hlr.render.LevelViews;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class UnloadedChunkGameTests {
    private static final BlockPos NEVER_VISITED = new BlockPos(300_008, 100, 300_008);
    private static final List<BlockPos> FAR_APART_NEVER_VISITED = List.of(
        new BlockPos(500_008, 100, 500_008), new BlockPos(-500_008, 100, 500_008), new BlockPos(500_008, 100, -500_008), new BlockPos(-500_008, 100, -500_008)
    );
    private static final List<BlockPos> EIGHT_FAR_APART_NEVER_VISITED = List.of(
        new BlockPos(700_008, 100, 0), new BlockPos(-700_008, 100, 0), new BlockPos(0, 100, 700_008), new BlockPos(0, 100, -700_008),
        new BlockPos(700_008, 100, 700_008), new BlockPos(-700_008, 100, 700_008), new BlockPos(700_008, 100, -700_008), new BlockPos(-700_008, 100, -700_008)
    );
    private static final int WIDEST_DISTANCE_IN_CHUNKS = 32;
    private static final double MOST_GAME_THREAD_MILLIS_PER_TICK_FOR_EIGHT_WIDEST_PICTURES = 30.0;
    private static final BlockPos SAVED_PLATFORM = new BlockPos(200_008, 100, 200_008);
    private static final BlockPos UNLOADING_PLATFORM = new BlockPos(920_008, 150, 8);
    private static final BlockPos MESHED_LAST = UNLOADING_PLATFORM.offset(0, -16, 64);
    private static final int WIDTH = 64;
    private static final int HEIGHT = 36;

    private UnloadedChunkGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void eightWidestPicturesAtOnceUseUnderThirtyMillisecondsOfEachTick(GameTestHelper helper) {
        LevelViewOptions widest = new LevelViewOptions(1.0F, 70.0F, WIDEST_DISTANCE_IN_CHUNKS, true);
        LevelView view = LevelViews.open(helper.getLevel());
        LevelCamera idle = view.createCamera(new CameraPose(0.0, 100.0, 0.0, 0.0F, 10.0F), WIDTH, HEIGHT, widest);
        CompletableFuture<?>[] pictures = EIGHT_FAR_APART_NEVER_VISITED.stream().map(place -> {
            LevelCamera camera = view.createCamera(new CameraPose(place.getX(), place.getY(), place.getZ(), 0.0F, 10.0F), WIDTH, HEIGHT, widest);
            return camera.render();
        }).toArray(CompletableFuture[]::new);
        AtomicReference<FrameStatistics> statistics = new AtomicReference<>();
        CompletableFuture<Void> all = CompletableFuture.allOf(pictures).whenComplete((done, failure) -> {
            statistics.set(idle.takeStatistics());
            view.close();
        });
        helper.startSequence()
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, all, "eight pictures at the widest distance"))
            .thenExecute(() -> {
                FrameStatistics taken = statistics.get();
                helper.assertTrue(
                    taken.tickCpuMillisAverage() <= MOST_GAME_THREAD_MILLIS_PER_TICK_FOR_EIGHT_WIDEST_PICTURES,
                    "the view took " + taken.tickCpuMillisAverage() + " ms of game thread a tick on average over " + taken.gameTicks() + " ticks"
                );
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void pictureOfNeverGeneratedChunksGeneratesNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        AtomicReference<CompletableFuture<Image>> image = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> image.set(GameTestSupport.pictureOf(level, lookingDown(NEVER_VISITED), WIDTH, HEIGHT)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, image.get(), "picture of never generated chunks"))
            .thenIdle(40)
            .thenExecute(() -> {
                GameTestSupport.assertNotLoaded(helper, new ChunkPos(NEVER_VISITED));
                Path world = level.getServer().getWorldPath(LevelResource.ROOT);
                String region = "r." + new ChunkPos(NEVER_VISITED).getRegionX() + "." + new ChunkPos(NEVER_VISITED).getRegionZ() + ".mca";
                helper.assertFalse(Files.exists(world.resolve("region").resolve(region)), "the picture created a region file");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 600)
    public static void widestPicturesAtOnceFinishWithinHalfAMinute(GameTestHelper helper) {
        LevelViewOptions widest = new LevelViewOptions(1.0F, 70.0F, WIDEST_DISTANCE_IN_CHUNKS, true);
        LevelView view = LevelViews.open(helper.getLevel());
        CompletableFuture<?>[] pictures = FAR_APART_NEVER_VISITED.stream().map(place -> {
            LevelCamera camera = view.createCamera(new CameraPose(place.getX(), place.getY(), place.getZ(), 0.0F, 10.0F), WIDTH, HEIGHT, widest);
            return camera.render();
        }).toArray(CompletableFuture[]::new);
        CompletableFuture<Void> all = CompletableFuture.allOf(pictures).whenComplete((done, failure) -> view.close());
        helper.startSequence()
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, all, "four pictures at the widest distance"))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void pictureReadsSavedChunkWithoutLoadingIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(SAVED_PLATFORM);
        AtomicReference<CompletableFuture<Image>> loaded = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> saved = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> buildPlatform(level, chunk, SAVED_PLATFORM))
            .thenIdle(20)
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                loaded.set(GameTestSupport.pictureOf(level, lookingDown(SAVED_PLATFORM), WIDTH, HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, loaded.get(), "picture of the loaded chunk"))
            .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, false))
            .thenWaitUntil(() -> GameTestSupport.assertNotLoaded(helper, chunk))
            .thenIdle(40)
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                saved.set(GameTestSupport.pictureOf(level, lookingDown(SAVED_PLATFORM), WIDTH, HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, saved.get(), "picture of the saved chunk"))
            .thenExecute(() -> {
                GameTestSupport.assertNotLoaded(helper, chunk);
                assertShowsRedPlatform(helper, saved.get().join());
                int differing = differingPixels(loaded.get().join(), saved.get().join());
                helper.assertTrue(differing <= 4, differing + " pixels differ between the loaded and the saved chunk");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, batch = "held_meshing", timeoutTicks = 1200)
    public static void chunkUnloadedBeforeTheDrawIsStillDrawnWhole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos unloading = new ChunkPos(UNLOADING_PLATFORM);
        ChunkPos held = new ChunkPos(MESHED_LAST);
        CameraPose pose = new CameraPose(UNLOADING_PLATFORM.getX() + 0.5, UNLOADING_PLATFORM.getY() + 6, UNLOADING_PLATFORM.getZ() - 4.5, 0.0F, 45.0F);
        CountDownLatch meshingHeld = new CountDownLatch(1);
        CountDownLatch meshingReleased = new CountDownLatch(1);
        AtomicReference<Runnable> restore = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> whole = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> unloadedBeforeTheDraw = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                buildPlatform(level, unloading, UNLOADING_PLATFORM);
                level.setChunkForced(held.x, held.z, true);
                level.getChunk(held.x, held.z);
                level.setBlockAndUpdate(MESHED_LAST, Blocks.ENDER_CHEST.defaultBlockState());
            })
            .thenIdle(20)
            .thenExecute(() -> level.setChunkForced(held.x, held.z, false))
            .thenIdle(20)
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                whole.set(GameTestSupport.pictureOf(level, pose, WIDTH, HEIGHT));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, whole.get(), "picture with every chunk loaded"))
            .thenExecute(() -> {
                restore.set(SwappedBlockEntityRenderer.install(BlockEntityType.ENDER_CHEST, chest -> holdingMeshing(chest, meshingHeld, meshingReleased)));
                level.setDayTime(GameTestSupport.NOON);
                unloadedBeforeTheDraw.set(GameTestSupport.pictureOf(level, pose, WIDTH, HEIGHT));
            })
            .thenWaitUntil(() -> helper.assertTrue(meshingHeld.getCount() == 0, "the ender chest has not been meshed"))
            .thenIdle(20)
            .thenExecute(() -> level.setChunkForced(unloading.x, unloading.z, false))
            .thenWaitUntil(() -> GameTestSupport.assertNotLoaded(helper, unloading))
            .thenExecute(() -> {
                helper.assertFalse(unloadedBeforeTheDraw.get().isDone(), "the picture did not wait for the held section");
                meshingReleased.countDown();
                finishMeshingWithinThisTick();
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, unloadedBeforeTheDraw.get(), "picture of a chunk that unloaded"))
            .thenExecute(() -> {
                restore.get().run();
                int differing = differingPixels(whole.get().join(), unloadedBeforeTheDraw.get().join());
                helper.assertTrue(differing <= 4, differing + " pixels differ after the chunk unloaded");
            })
            .thenSucceed();
    }

    private static BlockEntityRenderer<EnderChestBlockEntity> holdingMeshing(
        BlockEntityRenderer<EnderChestBlockEntity> enderChest, CountDownLatch held, CountDownLatch released
    ) {
        return new BlockEntityRenderer<>() {
            @Override
            public void render(EnderChestBlockEntity chest, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
                enderChest.render(chest, partialTick, pose, buffers, light, overlay);
            }

            @Override
            public boolean shouldRenderOffScreen(EnderChestBlockEntity chest) {
                held.countDown();
                try {
                    released.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return false;
            }
        };
    }

    private static void finishMeshingWithinThisTick() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void buildPlatform(ServerLevel level, ChunkPos chunk, BlockPos floor) {
        level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunk(chunk.x, chunk.z);
        for (BlockPos pos : BlockPos.betweenClosed(chunk.getMinBlockX(), floor.getY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), floor.getY(), chunk.getMaxBlockZ())) {
            level.setBlockAndUpdate(pos, Blocks.RED_CONCRETE.defaultBlockState());
        }
        level.setBlockAndUpdate(floor.offset(-3, 1, 0), Blocks.CHEST.defaultBlockState());
        ArmorStand stand = new ArmorStand(level, floor.getX() + 3.5, floor.getY() + 1, floor.getZ() + 0.5);
        level.addFreshEntity(stand);
    }

    private static CameraPose lookingDown(BlockPos floor) {
        return new CameraPose(floor.getX() + 0.5, floor.getY() + 6, floor.getZ() + 0.5, 0.0F, 90.0F);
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
