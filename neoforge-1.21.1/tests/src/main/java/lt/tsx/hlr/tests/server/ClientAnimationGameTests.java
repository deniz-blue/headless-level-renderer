package lt.tsx.hlr.tests.server;

import com.mojang.authlib.GameProfile;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class ClientAnimationGameTests {
    private static final String OWN_BATCH = "clientAnimations";
    private static final int TICKS_FOR_A_CAMEL_TO_SIT = 60;
    private static final int TICKS_FOR_A_TRIAL_SPAWNER_TO_WAKE = 10;
    private static final int TICKS_FOR_A_POLAR_BEAR_TO_STAND = 10;
    private static final int TICKS_FOR_A_SHULKER_TO_ARRIVE = 10;
    private static final int MILLISECONDS_OF_A_PEEK = 2500;
    private static final byte PEEK_EVENT = 64;

    private ClientAnimationGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void levelPictureShowsOpenChestLid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos chest = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(chest.getX() + 0.5, chest.getY() + 1.8, chest.getZ() - 1.2, 0.0F, 40.0F);
        AtomicReference<CompletableFuture<Image>> closed = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> opened = new AtomicReference<>();
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        helper.startSequence()
            .thenExecute(() -> closed.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, closed.get(), "picture of the closed chest"))
            .thenExecute(() -> level.blockEvent(chest, Blocks.CHEST, 1, 1))
            .thenIdle(2)
            .thenExecute(() -> opened.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, opened.get(), "picture of the open chest"))
            .thenExecute(() -> {
                level.removeBlock(chest, false);
                helper.assertFalse(Arrays.equals(closed.get().join().rgba(), opened.get().join().rgba()), "the open chest is drawn closed");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void serverSwingsLegsOfWalkingPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(new BlockPos(1, GameTestSupport.FLOOR_LAYER + 1, 4));
        GameProfile profile = new GameProfile(UUID.randomUUID(), "gt_walker");
        ServerPlayer walker = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        walker.setPos(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
        ServerGamePacketListenerImpl connection = new ServerGamePacketListenerImpl(
            level.getServer(), new Connection(PacketFlow.SERVERBOUND), walker, CommonListenerCookie.createInitial(profile, false)
        );
        for (int tick = 0; tick < 10; tick++) {
            walker.setPos(walker.position().add(0.2, 0.0, 0.0));
            connection.tick();
        }
        float speed = walker.walkAnimation.speed();
        helper.assertTrue(speed > 0.5F, "a walking player's legs hang still: walk animation speed = " + speed);
        helper.succeed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void levelPictureOpensEnchantingBookNearPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos table = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(table.getX() + 0.5, table.getY() + 2.0, table.getZ() - 1.5, 0.0F, 40.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        level.setBlockAndUpdate(table, Blocks.ENCHANTING_TABLE.defaultBlockState());
        ServerPlayer reader = GameTestSupport.addPlayerWithoutLogin(level, table.getX() + 1.5, table.getY(), table.getZ() + 0.5);
        helper.startSequence()
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the enchanting table"))
            .thenExecute(() -> {
                float open = ((EnchantingTableBlockEntity) level.getBlockEntity(table)).open;
                reader.discard();
                level.removeBlock(table, false);
                helper.assertTrue(open > 0.5F, "the book is drawn closed with a player beside it: open = " + open);
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void levelPictureSpinsSpawnerMobsAndVaultItemAndOpensPoweredHead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos spawner = helper.absolutePos(new BlockPos(1, GameTestSupport.FLOOR_LAYER + 1, 4));
        BlockPos trialSpawner = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        BlockPos vault = helper.absolutePos(new BlockPos(5, GameTestSupport.FLOOR_LAYER + 1, 4));
        BlockPos head = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 6));
        CameraPose pose = new CameraPose(trialSpawner.getX() + 0.5, trialSpawner.getY() + 3.0, trialSpawner.getZ() - 3.5, 0.0F, 35.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        level.setBlockAndUpdate(spawner, Blocks.SPAWNER.defaultBlockState());
        level.setBlockAndUpdate(trialSpawner, Blocks.TRIAL_SPAWNER.defaultBlockState());
        ((TrialSpawnerBlockEntity) level.getBlockEntity(trialSpawner)).setEntityId(EntityType.ZOMBIE, level.random);
        level.setBlockAndUpdate(vault, Blocks.VAULT.defaultBlockState());
        level.setBlockAndUpdate(head, Blocks.DRAGON_HEAD.defaultBlockState().setValue(SkullBlock.POWERED, true));
        ServerPlayer bystander = GameTestSupport.addPlayerWithoutLogin(level, spawner.getX() + 0.5, spawner.getY(), spawner.getZ() - 1.5);
        bystander.setGameMode(GameType.CREATIVE);
        helper.startSequence()
            .thenIdle(TICKS_FOR_A_TRIAL_SPAWNER_TO_WAKE)
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the spawners, vault and head"))
            .thenExecute(() -> {
                double spawnerSpin = ((SpawnerBlockEntity) level.getBlockEntity(spawner)).getSpawner().getSpin();
                double trialSpawnerSpin = ((TrialSpawnerBlockEntity) level.getBlockEntity(trialSpawner)).getTrialSpawner().getData().getSpin();
                float vaultSpin = ((VaultBlockEntity) level.getBlockEntity(vault)).getClientData().currentSpin();
                float headAnimation = ((SkullBlockEntity) level.getBlockEntity(head)).getAnimation(0.0F);
                bystander.discard();
                for (BlockPos placed : new BlockPos[] {spawner, trialSpawner, vault, head}) level.removeBlock(placed, false);
                helper.assertTrue(spawnerSpin > 0, "the mob in the spawner does not turn");
                helper.assertTrue(trialSpawnerSpin > 0, "the mob in the trial spawner does not turn");
                helper.assertTrue(vaultSpin != 0, "the item in the vault does not turn");
                helper.assertTrue(headAnimation > 0, "the powered dragon head keeps its mouth still");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void serverAnimatesWardenStrikeAndStandingPolarBearWithoutResizingIt(GameTestHelper helper) {
        Warden warden = helper.spawnWithNoFreeWill(EntityType.WARDEN, new BlockPos(2, GameTestSupport.FLOOR_LAYER + 1, 4));
        PolarBear bear = helper.spawnWithNoFreeWill(EntityType.POLAR_BEAR, new BlockPos(5, GameTestSupport.FLOOR_LAYER + 1, 4));
        float heightOnAllFours = bear.getBbHeight();
        warden.doHurtTarget(bear);
        boolean striking = warden.attackAnimationState.isStarted();
        warden.discard();
        bear.setStanding(true);
        helper.startSequence()
            .thenIdle(TICKS_FOR_A_POLAR_BEAR_TO_STAND)
            .thenExecute(() -> {
                float standing = bear.getStandingAnimationScale(1.0F);
                float height = bear.getBbHeight();
                bear.discard();
                helper.assertTrue(striking, "the striking warden is drawn idle");
                helper.assertTrue(standing > 0.9F, "the standing polar bear is drawn on all fours: " + standing);
                helper.assertTrue(height == heightOnAllFours, "standing changed the polar bear's size on the server: " + height);
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void serverPlaysPeekOfScaredArmadilloOnlyWhenItPeeks(GameTestHelper helper) {
        Armadillo armadillo = helper.spawnWithNoFreeWill(EntityType.ARMADILLO, new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        armadillo.switchToState(Armadillo.ArmadilloState.SCARED);
        helper.startSequence()
            .thenIdle(2)
            .thenExecute(() -> {
                long played = armadillo.peekAnimationState.getAccumulatedTime();
                helper.assertTrue(played >= MILLISECONDS_OF_A_PEEK, "an armadillo that has not peeked is drawn peeking: " + played);
                helper.getLevel().broadcastEntityEvent(armadillo, PEEK_EVENT);
            })
            .thenIdle(2)
            .thenExecute(() -> {
                long played = armadillo.peekAnimationState.getAccumulatedTime();
                armadillo.discard();
                helper.assertTrue(played < MILLISECONDS_OF_A_PEEK, "the peeking armadillo is drawn rolled up: " + played);
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void serverSlidesTeleportedShulker(GameTestHelper helper) {
        Shulker shulker = helper.spawnWithNoFreeWill(EntityType.SHULKER, new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        Vec3 destination = GameTestSupport.onFloor(helper, 6.5, 4.5);
        helper.startSequence()
            .thenIdle(2)
            .thenExecute(() -> shulker.setPos(destination.x, destination.y, destination.z))
            .thenIdle(2)
            .thenExecute(() -> {
                Optional<Vec3> slide = shulker.getRenderPosition(1.0F);
                helper.assertTrue(slide.isPresent() && slide.get().x < 0, "the teleported shulker is not drawn on its way from the left: " + slide);
            })
            .thenIdle(TICKS_FOR_A_SHULKER_TO_ARRIVE)
            .thenExecute(() -> {
                Optional<Vec3> slide = shulker.getRenderPosition(1.0F);
                shulker.discard();
                helper.assertTrue(slide.isEmpty(), "the teleported shulker never arrives: " + slide);
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void levelPictureShowsBlockDisplay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(at.getX() + 0.5, at.getY() + 1.8, at.getZ() - 1.2, 0.0F, 40.0F);
        AtomicReference<CompletableFuture<Image>> empty = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> shown = new AtomicReference<>();
        AtomicReference<Entity> display = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> empty.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, empty.get(), "picture of the empty floor"))
            .thenExecute(() -> {
                display.set(helper.spawn(EntityType.BLOCK_DISPLAY, new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4)));
                CompoundTag saved = display.get().saveWithoutId(new CompoundTag());
                saved.put("block_state", NbtUtils.writeBlockState(Blocks.DIAMOND_BLOCK.defaultBlockState()));
                display.get().load(saved);
                shown.set(GameTestSupport.pictureOf(level, pose, 64, 36));
            })
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, shown.get(), "picture of the block display"))
            .thenExecute(() -> {
                display.get().discard();
                helper.assertFalse(Arrays.equals(empty.get().join().rgba(), shown.get().join().rgba()), "the block display is not drawn");
            })
            .thenSucceed();
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = OWN_BATCH)
    public static void levelPicturePosesSittingCamelRolledArmadilloAndShootingBreeze(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Camel camel = helper.spawnWithNoFreeWill(EntityType.CAMEL, new BlockPos(2, GameTestSupport.FLOOR_LAYER + 1, 4));
        Armadillo armadillo = helper.spawnWithNoFreeWill(EntityType.ARMADILLO, new BlockPos(5, GameTestSupport.FLOOR_LAYER + 1, 4));
        Breeze breeze = helper.spawnWithNoFreeWill(EntityType.BREEZE, new BlockPos(5, GameTestSupport.FLOOR_LAYER + 1, 6));
        BlockPos middle = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(middle.getX() + 0.5, middle.getY() + 3.0, middle.getZ() - 3.5, 0.0F, 35.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        camel.sitDown();
        armadillo.rollUp();
        breeze.setPose(Pose.SHOOTING);
        helper.startSequence()
            .thenIdle(TICKS_FOR_A_CAMEL_TO_SIT)
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the camel and armadillo"))
            .thenExecute(() -> {
                helper.assertTrue(camel.sitPoseAnimationState.isStarted(), "the sitting camel is drawn standing");
                helper.assertTrue(
                    armadillo.rollUpAnimationState.isStarted() || armadillo.peekAnimationState.isStarted(), "the rolled up armadillo is not animated"
                );
                helper.assertTrue(breeze.shoot.isStarted(), "the shooting breeze is not animated");
                camel.discard();
                armadillo.discard();
                breeze.discard();
            })
            .thenSucceed();
    }
}
