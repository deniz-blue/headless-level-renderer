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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class ClientAnimationGameTests {
    private static final String OWN_BATCH = "clientAnimations";
    private static final int TICKS_FOR_A_CAMEL_TO_SIT = 60;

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
    public static void levelPictureOpensEnchantingBookNearPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos table = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(table.getX() + 0.5, table.getY() + 2.0, table.getZ() - 1.5, 0.0F, 40.0F);
        AtomicReference<CompletableFuture<Image>> picture = new AtomicReference<>();
        level.setBlockAndUpdate(table, Blocks.ENCHANTING_TABLE.defaultBlockState());
        ServerPlayer reader = helper.makeMockServerPlayerInLevel();
        reader.teleportTo(table.getX() + 1.5, table.getY(), table.getZ() + 0.5);
        helper.startSequence()
            .thenExecute(() -> picture.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, picture.get(), "picture of the enchanting table"))
            .thenExecute(() -> {
                float open = ((EnchantingTableBlockEntity) level.getBlockEntity(table)).open;
                level.getServer().getPlayerList().remove(reader);
                level.removeBlock(table, false);
                helper.assertTrue(open > 0.5F, "the book is drawn closed with a player beside it: open = " + open);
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
