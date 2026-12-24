package lt.tsx.hlr.tests.server;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.RenderedFrame;
import lt.tsx.hlr.render.LevelViews;
import lt.tsx.hlr.render.PictureViews;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

final class GameTestSupport {
    static final String FLOOR_STRUCTURE = "stone_floor";
    static final int FLOOR_LAYER = 1;
    static final double STANDING_HEIGHT = FLOOR_LAYER + 1.0;
    static final int NOON = 6000;

    private GameTestSupport() {
    }

    static Vec3 onFloor(GameTestHelper helper, double x, double z) {
        return helper.absoluteVec(new Vec3(x, STANDING_HEIGHT, z));
    }

    // Create sends a packet at login, which NeoForge refuses to send to GameTestHelper's mock connection.
    static ServerPlayer addPlayerWithoutLogin(ServerLevel level, double x, double y, double z) {
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "gt_player"));
        player.moveTo(x, y, z);
        level.addNewPlayer(player);
        return player;
    }

    static CompletableFuture<Image> pictureOf(ServerLevel level, CameraPose pose, int width, int height) {
        LevelView view = LevelViews.open(level);
        return view.createCamera(pose, width, height).render()
            .whenComplete((frame, failure) -> view.close())
            .thenApply(RenderedFrame::pixels);
    }

    static CompletableFuture<Image> pictureThroughKeptView(ServerLevel level, CameraPose pose, int width, int height) {
        LevelView view = PictureViews.borrow(level);
        return view.createCamera(pose, width, height).render()
            .whenComplete((frame, failure) -> view.close())
            .thenApply(RenderedFrame::pixels);
    }

    static void load(ServerLevel level, BlockPos pos, Consumer<CompoundTag> change) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        CompoundTag saved = blockEntity.saveWithFullMetadata(level.registryAccess());
        change.accept(saved);
        blockEntity.loadWithComponents(saved, level.registryAccess());
        BlockState state = level.getBlockState(pos);
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
    }

    static void assertNotLoaded(GameTestHelper helper, ChunkPos chunk) {
        ServerLevel level = helper.getLevel();
        ChunkMap chunks = level.getChunkSource().chunkMap;
        helper.assertTrue(chunks.getVisibleChunkIfPresent(chunk.toLong()) == null, "chunk " + chunk + " is loaded");
        helper.assertFalse(chunks.pendingUnloads.containsKey(chunk.toLong()), "chunk " + chunk + " is still unloading");
        helper.assertFalse(level.areEntitiesLoaded(chunk.toLong()), "entities of chunk " + chunk + " are loaded");
    }

    static void assertFinished(GameTestHelper helper, CompletableFuture<?> work, String what) {
        if (work.isCompletedExceptionally()) {
            Throwable failure = work.exceptionNow();
            helper.fail(what + " failed: " + (failure.getMessage() != null ? failure.getMessage() : failure.toString()));
        }
        helper.assertTrue(work.isDone(), what + " has not finished");
    }
}
