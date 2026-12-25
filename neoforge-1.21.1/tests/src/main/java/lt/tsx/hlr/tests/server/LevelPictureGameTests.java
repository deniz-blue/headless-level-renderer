package lt.tsx.hlr.tests.server;

import com.mojang.authlib.GameProfile;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import lt.tsx.hlr.render.LevelViews;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class LevelPictureGameTests {
    private LevelPictureGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureLeavesOutOnlyWhatFailsToDraw(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos healthy = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        BlockPos throwing = healthy.offset(1, 0, 0);
        BlockPos unshadable = healthy.offset(-1, 0, 0);
        BlockPos asserting = healthy.offset(0, 0, 1);
        CameraPose pose = new CameraPose(healthy.getX() + 0.5, healthy.getY() + 3.0, healthy.getZ() + 0.5, 0.0F, 90.0F);
        AtomicReference<CompletableFuture<Image>> healthyOnly = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> allThree = new AtomicReference<>();
        AtomicReference<Runnable> restore = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                level.setBlockAndUpdate(healthy, Blocks.CHEST.defaultBlockState());
                healthyOnly.set(GameTestSupport.pictureOf(level, pose, 96, 54));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, healthyOnly.get(), "picture of one chest"))
            .thenExecute(() -> {
                restore.set(FailingChestRenderer.install(throwing, unshadable, asserting));
                level.setBlockAndUpdate(throwing, Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(unshadable, Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(asserting, Blocks.CHEST.defaultBlockState());
                allThree.set(GameTestSupport.pictureOf(level, pose, 96, 54));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, allThree.get(), "picture with three chests that fail to draw"))
            .thenExecute(() -> {
                restore.get().run();
                helper.assertTrue(
                    Arrays.equals(healthyOnly.get().join().rgba(), allThree.get().join().rgba()), "a chest that fails to draw changes more than itself"
                );
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, batch = "freed_memory", timeoutTicks = 1200)
    public static void memoryIsGivenBackOnlyWhileNobodyIsOnline(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<ServerPlayer> online = onlinePlayers(level);
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes(new byte[] {9}), "gt_online"));
        CameraPose pose = new CameraPose(helper.absolutePos(BlockPos.ZERO).getX(), helper.absolutePos(BlockPos.ZERO).getY() + 8, helper.absolutePos(BlockPos.ZERO).getZ(), 0.0F, 45.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        AtomicLong collectionsBefore = new AtomicLong();
        helper.startSequence()
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture before the release"))
            .thenExecute(() -> {
                LevelViews.closeServerViews();
                collectionsBefore.set(fullCollections());
                // Create broadcasts to every listed player and a FakePlayer cannot be sent its packets, so the player is listed within one tick.
                online.add(player);
                boolean released = LevelViews.releaseUnusedModelsAndTextures();
                LevelViews.tickServerViews();
                LevelViews.runOnServerRenderThread(() -> {
                });
                online.remove(player);
                helper.assertTrue(released, "the models and textures were not released");
                helper.assertTrue(fullCollections() == collectionsBefore.get(), "the server was stopped for a collection while a player was online");
            })
            .thenWaitUntil(() -> helper.assertTrue(fullCollections() > collectionsBefore.get(), "the memory was not given back once nobody was online"))
            .thenExecute(() -> {
                collectionsBefore.set(fullCollections());
                picture.set(GameTestSupport.pictureOf(level, pose, 64, 36));
            })
            .thenWaitUntil(() -> helper.assertTrue(fullCollections() > collectionsBefore.get(), "the memory that loading again took was not given back"))
            .thenExecute(() -> helper.assertTrue(picture.get().isDone(), "the server was stopped for a collection while a view was open"))
            .thenSucceed();
    }

    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> onlinePlayers(ServerLevel level) {
        try {
            Field players = PlayerList.class.getDeclaredField("players");
            players.setAccessible(true);
            return (List<ServerPlayer>) players.get(level.getServer().getPlayerList());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long fullCollections() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
            .filter(collector -> collector.getName().equals("G1 Old Generation"))
            .mapToLong(GarbageCollectorMXBean::getCollectionCount)
            .sum();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, batch = "failing_render_thread", timeoutTicks = 600)
    public static void levelPictureIsDrawnAfterATaskOnTheRenderThreadThrowsAnError(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos middle = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(middle.getX() + 0.5, middle.getY() + 3, middle.getZ() + 0.5, 0.0F, 90.0F);
        AtomicReference<CompletableFuture<Image>> before = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> after = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> before.set(GameTestSupport.pictureOf(level, pose, 96, 54)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, before.get(), "picture before the failing task"))
            .thenExecute(() -> {
                Minecraft.getInstance().execute(() -> {
                    throw new AssertionError("this task fails");
                });
                after.set(GameTestSupport.pictureOf(level, pose, 96, 54));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, after.get(), "picture after the failing task"))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, batch = "broken_mid_picture", timeoutTicks = 600)
    public static void levelPictureLeavesOutABlockEntityBrokenWhileItIsBeingDrawn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos middle = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        List<BlockPos> chests = List.of(middle.west(2), middle.east(2));
        chests.forEach(chest -> level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState()));
        CameraPose above = new CameraPose(middle.getX() + 0.5, middle.getY() + 3, middle.getZ() + 0.5, 0.0F, 90.0F);
        List<BlockPos> drawn = new CopyOnWriteArrayList<>();
        AtomicBoolean drewARemovedChest = new AtomicBoolean();
        AtomicReference<Runnable> restore = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, above, 96, 54)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture before the renderer is replaced"))
            .thenExecute(() -> {
                restore.set(SwappedBlockEntityRenderer.install(BlockEntityType.CHEST, original -> (chest, partialTick, pose, buffers, light, overlay) -> {
                    if (chests.contains(chest.getBlockPos())) {
                        drawn.add(chest.getBlockPos());
                        if (chest.isRemoved()) drewARemovedChest.set(true);
                        LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(15));
                    }
                    original.render(chest, partialTick, pose, buffers, light, overlay);
                }));
                picture.set(GameTestSupport.pictureOf(level, above, 96, 54));
            })
            .thenWaitUntil(() -> helper.assertFalse(drawn.isEmpty(), "no chest has been drawn yet"))
            .thenExecute(() -> level.removeBlock(chests.get(1 - chests.indexOf(drawn.getFirst())), false))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture with a chest broken halfway"))
            .thenExecute(() -> {
                restore.get().run();
                helper.assertFalse(drewARemovedChest.get(), "a broken chest was drawn");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 600)
    public static void levelPictureFinishesWhileABlockInItKeepsChanging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos changing = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(changing.getX() + 0.5, changing.getY() + 3, changing.getZ() + 0.5, 0.0F, 90.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        helper.onEachTick(() -> level.setBlockAndUpdate(
            changing, (level.getGameTime() % 2 == 0 ? Blocks.RED_CONCRETE : Blocks.BLUE_CONCRETE).defaultBlockState()
        ));
        helper.startSequence()
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, pose, 96, 54)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of a changing block"))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, batch = "released_models", timeoutTicks = 1200)
    public static void pictureAfterReleasingModelsAndTexturesIsTheSame(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos middle = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(middle.getX() + 0.5, middle.getY() + 4, middle.getZ() + 0.5, 0.0F, 90.0F);
        AtomicReference<CompletableFuture<Image>> before = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> after = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                level.setDayTime(GameTestSupport.NOON);
                for (int x = -2; x <= 2; x++) {
                    level.setBlockAndUpdate(middle.offset(x, 0, -1), Blocks.OAK_FENCE.defaultBlockState());
                    level.setBlockAndUpdate(middle.offset(x, 0, 1), Blocks.GLASS_PANE.defaultBlockState());
                    level.setBlockAndUpdate(middle.offset(x, 0, 0), Blocks.REDSTONE_WIRE.defaultBlockState());
                }
                level.setBlockAndUpdate(middle.offset(0, 0, 2), Blocks.CHEST.defaultBlockState());
            })
            .thenIdle(5)
            .thenExecute(() -> before.set(GameTestSupport.pictureOf(level, pose, 160, 90)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, before.get(), "picture before the release"))
            .thenExecute(() -> {
                LevelViews.closeServerViews();
                helper.assertTrue(LevelViews.releaseUnusedModelsAndTextures(), "the models and textures were not released");
                level.setDayTime(GameTestSupport.NOON);
                after.set(GameTestSupport.pictureOf(level, pose, 160, 90));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, after.get(), "picture after the release"))
            .thenExecute(() -> helper.assertTrue(
                Arrays.equals(before.get().join().rgba(), after.get().join().rgba()), "the picture changed after loading the models and textures again"
            ))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsFishingLine(GameTestHelper helper) {
        ServerPlayer angler = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(new byte[] {8}), "gt_fishing"));
        angler.setPos(GameTestSupport.onFloor(helper, 1.5, 1.5));
        angler.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
        FishingHook hook = new FishingHook(angler, helper.getLevel(), 0, 0);
        Vec3 eye = GameTestSupport.onFloor(helper, 1.5, 6.5).add(0, 1.6, 0);
        CameraPose pose = new CameraPose(eye.x, eye.y, eye.z, 180.0F, 10.0F);
        AtomicReference<CompletableFuture<Image>> image = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> {
                helper.getLevel().addFreshEntity(hook);
                image.set(GameTestSupport.pictureOf(helper.getLevel(), pose, 64, 36));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, image.get(), "picture with a fishing line"))
            .thenExecute(hook::discard)
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsMapInItemFrame(GameTestHelper helper) {
        BlockPos framePos = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 5));
        CameraPose pose = new CameraPose(framePos.getX() + 0.5, framePos.getY() + 2.0, framePos.getZ() - 0.5, 0.0F, 60.0F);
        ServerLevel level = helper.getLevel();
        AtomicReference<CompletableFuture<Image>> withoutFrame = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> withFrame = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> withoutFrame.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, withoutFrame.get(), "picture without the frame"))
            .thenExecute(() -> {
                ItemFrame frame = new ItemFrame(level, framePos, Direction.UP);
                frame.setItem(MapItem.create(level, framePos.getX(), framePos.getZ(), (byte) 0, true, false));
                level.addFreshEntity(frame);
                withFrame.set(GameTestSupport.pictureOf(level, pose, 64, 36));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, withFrame.get(), "picture with the frame"))
            .thenExecute(() -> helper.assertFalse(
                Arrays.equals(withoutFrame.get().join().rgba(), withFrame.get().join().rgba()), "the item frame holding a map is not drawn"
            ))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelPictureShowsPlayerHeadWithProfile(GameTestHelper helper) {
        BlockPos headPos = helper.absolutePos(new BlockPos(5, GameTestSupport.FLOOR_LAYER + 1, 2));
        CameraPose pose = new CameraPose(headPos.getX() + 0.5, headPos.getY() + 1.5, headPos.getZ() - 1.0, 0.0F, 45.0F);
        ServerLevel level = helper.getLevel();
        AtomicReference<CompletableFuture<Image>> withoutHead = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> withHead = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> withoutHead.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, withoutHead.get(), "picture without the head"))
            .thenExecute(() -> {
                level.setBlockAndUpdate(headPos, Blocks.PLAYER_HEAD.defaultBlockState());
                ((SkullBlockEntity) level.getBlockEntity(headPos)).setOwner(new ResolvableProfile(new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "headlessmc")));
                withHead.set(GameTestSupport.pictureOf(level, pose, 64, 36));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, withHead.get(), "picture with the head"))
            .thenExecute(() -> helper.assertFalse(
                Arrays.equals(withoutHead.get().join().rgba(), withHead.get().join().rgba()), "the player head with a profile is not drawn"
            ))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void levelCameraRendersAtItsSize(GameTestHelper helper) {
        Vec3 eye = GameTestSupport.onFloor(helper, 1.5, 1.5).add(0, 1.6, 0);
        CameraPose pose = new CameraPose(eye.x, eye.y, eye.z, 0.0F, 30.0F);
        CompletableFuture<Image> image = GameTestSupport.pictureOf(helper.getLevel(), pose, 32, 18);
        helper.startSequence()
            .thenWaitUntil(() -> {
                GameTestSupport.assertFinished(helper, image, "level picture");
                helper.assertTrue(image.join().width() == 32 && image.join().height() == 18, "picture has the wrong size");
            })
            .thenSucceed();
    }
}
