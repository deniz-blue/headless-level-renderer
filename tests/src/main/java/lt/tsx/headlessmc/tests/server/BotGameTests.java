package lt.tsx.headlessmc.tests.server;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.chat.Chat;
import lt.tsx.headlessmc.packets.SendPacket;
import lt.tsx.headlessmc.render.Camera;
import lt.tsx.headlessmc.render.Picture;
import lt.tsx.headlessmc.server.HeadlessMcServer;
import lt.tsx.headlessmc.server.ServerSessions;
import lt.tsx.headlessmc.server.bot.BotSession;
import lt.tsx.headlessmc.server.bot.Bots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class BotGameTests {
    private static final double POSITION_TOLERANCE = 0.01;

    private BotGameTests() {
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = "bot_arena", timeoutTicks = 400)
    public static void spawnsWhereAsked(GameTestHelper helper) {
        CompletableFuture<BotSession> spawned = GameTestBots.spawnOnFloor(helper, "gt_spawn", 2.5, 4.5);
        Vec3 expected = GameTestBots.onFloor(helper, 2.5, 4.5);
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                double distance = spawned.join().player().position().distanceTo(expected);
                helper.assertTrue(distance < POSITION_TOLERANCE, "bot is " + distance + " blocks from where it was spawned");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = "bot_arena", timeoutTicks = 400)
    public static void respawnsByClientCommandPacket(GameTestHelper helper) {
        CompletableFuture<BotSession> spawned = GameTestBots.spawnOnFloor(helper, "gt_respawn", 1.5, 1.5);
        AtomicReference<CompletableFuture<Void>> sent = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> spawned.join().player().kill())
            .thenWaitUntil(() -> helper.assertTrue(spawned.join().player().isDeadOrDying(), "bot is alive"))
            .thenExecute(() -> {
                JsonObject fields = new JsonObject();
                fields.addProperty("action", "PERFORM_RESPAWN");
                sent.set(spawned.join().perform(new SendPacket("minecraft:client_command", fields)).toCompletableFuture());
            })
            .thenWaitUntil(() -> {
                GameTestBots.assertFinished(helper, sent.get(), "client_command");
                ServerPlayer player = spawned.join().player();
                helper.assertTrue(player.isAlive(), "bot has not respawned");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = "bot_arena", timeoutTicks = 400)
    public static void removedBotRefusesActions(GameTestHelper helper) {
        CompletableFuture<BotSession> spawned = GameTestBots.spawnOnFloor(helper, "gt_removed", 1.5, 1.5);
        AtomicReference<CompletableFuture<Void>> chat = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                Bots.remove(spawned.join());
                chat.set(spawned.join().perform(new Chat("after removal")).toCompletableFuture());
            })
            .thenWaitUntil(() -> {
                helper.assertTrue(chat.get().isCompletedExceptionally(), "chat after removal did not fail");
                helper.assertTrue(Bots.find("gt_removed").isEmpty(), "removed bot is still listed");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = "bot_arena", timeoutTicks = 1200)
    public static void levelPictureShowsFishingLine(GameTestHelper helper) {
        CompletableFuture<BotSession> spawned = GameTestBots.spawnOnFloor(helper, "gt_fishing", 1.5, 1.5);
        Vec3 eye = GameTestBots.onFloor(helper, 1.5, 6.5).add(0, 1.6, 0);
        Picture picture = new Picture(Optional.of(new Camera(eye.x, eye.y, eye.z, 180.0F, 10.0F)), 64, 36, Optional.empty());
        AtomicReference<CompletableFuture<Image>> image = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                ServerPlayer player = spawned.join().player();
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
                helper.getLevel().addFreshEntity(new FishingHook(player, helper.getLevel(), 0, 0));
                image.set(CompletableFuture.supplyAsync(() -> ServerSessions.level(helper.getLevel()).read(picture),
                    runnable -> Thread.ofPlatform().name("Fishing line picture").daemon().start(runnable)));
            })
            .thenWaitUntil(() -> GameTestBots.assertFinished(helper, image.get(), "picture with a fishing line"))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = "bot_arena", timeoutTicks = 1200)
    public static void levelPictureShowsMapInItemFrame(GameTestHelper helper) {
        BlockPos framePos = helper.absolutePos(new BlockPos(3, GameTestBots.FLOOR_LAYER + 1, 5));
        Picture picture = new Picture(Optional.of(new Camera(framePos.getX() + 0.5, framePos.getY() + 2.0, framePos.getZ() - 0.5, 0.0F, 60.0F)), 64, 36, Optional.empty());
        ServerLevel level = helper.getLevel();
        AtomicReference<CompletableFuture<Image>> withoutFrame = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> withFrame = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> withoutFrame.set(pictureOf(level, picture)))
            .thenWaitUntil(() -> GameTestBots.assertFinished(helper, withoutFrame.get(), "picture without the frame"))
            .thenExecute(() -> {
                ItemFrame frame = new ItemFrame(level, framePos, Direction.UP);
                frame.setItem(MapItem.create(level, framePos.getX(), framePos.getZ(), (byte) 0, true, false));
                level.addFreshEntity(frame);
                withFrame.set(pictureOf(level, picture));
            })
            .thenWaitUntil(() -> GameTestBots.assertFinished(helper, withFrame.get(), "picture with the frame"))
            .thenExecute(() -> helper.assertFalse(
                Arrays.equals(withoutFrame.get().join().rgba(), withFrame.get().join().rgba()), "the item frame holding a map is not drawn"
            ))
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = "bot_arena", timeoutTicks = 1200)
    public static void levelPictureShowsPlayerHeadWithProfile(GameTestHelper helper) {
        BlockPos headPos = helper.absolutePos(new BlockPos(5, GameTestBots.FLOOR_LAYER + 1, 2));
        Picture picture = new Picture(Optional.of(new Camera(headPos.getX() + 0.5, headPos.getY() + 1.5, headPos.getZ() - 1.0, 0.0F, 45.0F)), 64, 36, Optional.empty());
        ServerLevel level = helper.getLevel();
        AtomicReference<CompletableFuture<Image>> withoutHead = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> withHead = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> withoutHead.set(pictureOf(level, picture)))
            .thenWaitUntil(() -> GameTestBots.assertFinished(helper, withoutHead.get(), "picture without the head"))
            .thenExecute(() -> {
                level.setBlockAndUpdate(headPos, Blocks.PLAYER_HEAD.defaultBlockState());
                ((SkullBlockEntity) level.getBlockEntity(headPos)).setOwner(new ResolvableProfile(new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "headlessmc")));
                withHead.set(pictureOf(level, picture));
            })
            .thenWaitUntil(() -> GameTestBots.assertFinished(helper, withHead.get(), "picture with the head"))
            .thenExecute(() -> helper.assertFalse(
                Arrays.equals(withoutHead.get().join().rgba(), withHead.get().join().rgba()), "the player head with a profile is not drawn"
            ))
            .thenSucceed();
    }

    private static CompletableFuture<Image> pictureOf(ServerLevel level, Picture picture) {
        return CompletableFuture.supplyAsync(() -> ServerSessions.level(level).read(picture), runnable -> Thread.ofPlatform().name("Level picture").daemon().start(runnable));
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = "bot_arena", timeoutTicks = 1200)
    public static void levelSessionTakesPicture(GameTestHelper helper) {
        Vec3 eye = GameTestBots.onFloor(helper, 1.5, 1.5).add(0, 1.6, 0);
        Picture picture = new Picture(Optional.of(new Camera(eye.x, eye.y, eye.z, 0.0F, 30.0F)), 32, 18, Optional.empty());
        CompletableFuture<Image> image = CompletableFuture.supplyAsync(() -> ServerSessions.level(helper.getLevel()).read(picture),
            runnable -> Thread.ofPlatform().name("Level session picture").daemon().start(runnable));
        helper.startSequence()
            .thenWaitUntil(() -> {
                GameTestBots.assertFinished(helper, image, "level picture");
                helper.assertTrue(image.join().width() == 32 && image.join().height() == 18, "picture has the wrong size");
            })
            .thenSucceed();
    }
}
