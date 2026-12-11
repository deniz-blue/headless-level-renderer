package lt.tsx.hlr.tests.server;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class KeptViewGameTests {
    private static final int SIDE = 64;
    private static final String BATCH_WITH_NOTHING_ELSE_CHANGING_THE_LEVEL = "keptView";
    private static final BlockPos FAR_FROM_OTHER_TESTS = new BlockPos(400_008, 100, 400_008);
    private static final int CHUNKS_PAST_A_FORCED_ONE_THAT_ARE_NOT_FULLY_LOADED = 3;

    private KeptViewGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = BATCH_WITH_NOTHING_ELSE_CHANGING_THE_LEVEL)
    public static void keptViewDrawsBlockChangeLikeFreshView(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = GameTestSupport.onFloor(helper, 4.5, 4.5).add(0, 4, 0);
        CameraPose seeingOnlyOwnFloor = new CameraPose(eye.x, eye.y, eye.z, 0.0F, 90.0F);
        BlockPos column = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        AtomicReference<CompletableFuture<Image>> before = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> kept = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> fresh = new AtomicReference<>();
        level.setDayTime(GameTestSupport.NOON);
        helper.startSequence()
            .thenExecute(() -> before.set(GameTestSupport.pictureThroughKeptView(level, seeingOnlyOwnFloor, SIDE, SIDE)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, before.get(), "first picture through the kept view"))
            .thenExecute(() -> {
                level.setBlockAndUpdate(column, Blocks.RED_CONCRETE.defaultBlockState());
                level.setBlockAndUpdate(column.east(), Blocks.GLOWSTONE.defaultBlockState());
            })
            .thenIdle(5)
            .thenExecute(() -> kept.set(GameTestSupport.pictureThroughKeptView(level, seeingOnlyOwnFloor, SIDE, SIDE)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, kept.get(), "second picture through the kept view"))
            .thenExecute(() -> fresh.set(GameTestSupport.pictureOf(level, seeingOnlyOwnFloor, SIDE, SIDE)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, fresh.get(), "picture through a fresh view"))
            .thenExecute(() -> {
                helper.assertFalse(Arrays.equals(before.get().join().rgba(), kept.get().join().rgba()), "the kept view does not draw the changed blocks");
                helper.assertTrue(Arrays.equals(kept.get().join().rgba(), fresh.get().join().rgba()), "the kept view and a fresh view draw different pictures");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = BATCH_WITH_NOTHING_ELSE_CHANGING_THE_LEVEL)
    public static void keptViewDrawsNewLightInChunkNoLongerFullyLoaded(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        ChunkPos forced = new ChunkPos(FAR_FROM_OTHER_TESTS);
        ChunkPos edge = new ChunkPos(forced.x + CHUNKS_PAST_A_FORCED_ONE_THAT_ARE_NOT_FULLY_LOADED, forced.z);
        int floor = FAR_FROM_OTHER_TESTS.getY();
        BlockPos lampAcrossTheBorder = new BlockPos(edge.getMinBlockX() - 2, floor + 1, edge.getMinBlockZ() + 8);
        BlockPos litByLamp = new BlockPos(edge.getMinBlockX() + 1, floor + 1, lampAcrossTheBorder.getZ());
        CameraPose seeingOnlyEdgeChunk = new CameraPose(edge.getMinBlockX() + 6.5, floor + 9, lampAcrossTheBorder.getZ() + 0.5, 0.0F, 90.0F);
        nether.setChunkForced(forced.x, forced.z, true);
        nether.setChunkForced(edge.x, edge.z, true);
        for (BlockPos pos : BlockPos.betweenClosed(edge.getMinBlockX() - 6, floor, edge.getMinBlockZ(), edge.getMaxBlockX(), floor + 12, edge.getMaxBlockZ())) {
            nether.setBlockAndUpdate(pos, pos.getY() == floor ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        AtomicReference<CompletableFuture<Image>> before = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> kept = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> fresh = new AtomicReference<>();
        helper.startSequence()
            .thenIdle(20)
            .thenExecute(() -> nether.setChunkForced(edge.x, edge.z, false))
            .thenWaitUntil(() -> assertInMemoryButNotFullyLoaded(helper, nether, edge))
            .thenIdle(10)
            .thenExecute(() -> before.set(GameTestSupport.pictureThroughKeptView(nether, seeingOnlyEdgeChunk, SIDE, SIDE)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, before.get(), "first picture through the kept view"))
            .thenExecute(() -> nether.setBlockAndUpdate(lampAcrossTheBorder, Blocks.GLOWSTONE.defaultBlockState()))
            .thenIdle(20)
            .thenExecute(() -> {
                assertInMemoryButNotFullyLoaded(helper, nether, edge);
                helper.assertTrue(nether.getBrightness(LightLayer.BLOCK, litByLamp) > 0, "the lamp does not light the edge chunk");
                kept.set(GameTestSupport.pictureThroughKeptView(nether, seeingOnlyEdgeChunk, SIDE, SIDE));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, kept.get(), "second picture through the kept view"))
            .thenExecute(() -> fresh.set(GameTestSupport.pictureOf(nether, seeingOnlyEdgeChunk, SIDE, SIDE)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, fresh.get(), "picture through a fresh view"))
            .thenExecute(() -> {
                assertInMemoryButNotFullyLoaded(helper, nether, edge);
                nether.setChunkForced(forced.x, forced.z, false);
                helper.assertTrue(Arrays.equals(kept.get().join().rgba(), fresh.get().join().rgba()), "the kept view and a fresh view light the edge chunk differently");
                helper.assertFalse(Arrays.equals(before.get().join().rgba(), kept.get().join().rgba()), "the kept view does not draw the new light");
            })
            .thenSucceed();
    }

    private static void assertInMemoryButNotFullyLoaded(GameTestHelper helper, ServerLevel level, ChunkPos chunk) {
        helper.assertTrue(level.getChunkSource().chunkMap.getVisibleChunkIfPresent(chunk.toLong()) != null, "chunk " + chunk + " left memory");
        helper.assertTrue(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null, "chunk " + chunk + " is fully loaded");
    }
}
