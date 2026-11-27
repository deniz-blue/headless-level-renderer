package blue.deniz.headlessrenderer.server;

import static blue.deniz.headlessrenderer.server.GameTestBots.FLOOR_LAYER;

import blue.deniz.botplayers.BotPlayer;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("headlessrendererserver")
@PrefixGameTestTemplate(false)
public final class BotGameTests {
    private static final double WALK_TOLERANCE = 0.1;
    private static final double STOPPED_SPEED = 0.01;

    private BotGameTests() {
    }

    @GameTest(template = "bot_arena", timeoutTicks = 400)
    public static void walkAndPlace(GameTestHelper helper) {
        BotWalks walks = new BotWalks();
        CompletableFuture<BotPlayer> spawned = GameTestBots.spawnOnFloor(helper, "gt_walker", 1.5, 1.5);
        Vec3 destination = GameTestBots.onFloor(helper, 1.5, 6.5);
        BlockPos relativeFloor = new BlockPos(2, FLOOR_LAYER, 6);
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> walks.start(spawned.join(), destination.x, destination.z))
            .thenWaitUntil(() -> {
                walks.tick();
                ServerPlayer player = spawned.join().player();
                double remaining = player.position().distanceTo(destination);
                helper.assertTrue(remaining < WALK_TOLERANCE, "bot is " + remaining + " blocks from the destination");
                helper.assertTrue(player.getDeltaMovement().horizontalDistance() < STOPPED_SPEED, "bot is still moving");
            })
            .thenExecute(() -> placeStone(spawned.join(), helper.absolutePos(relativeFloor)))
            .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.STONE, relativeFloor.above()))
            .thenSucceed();
    }

    private static void placeStone(BotPlayer bot, BlockPos floorBlock) {
        bot.player().getInventory().setItem(bot.player().getInventory().selected, new ItemStack(Items.STONE, 4));
        bot.actions().useItemOnBlock(InteractionHand.MAIN_HAND, floorBlock, Direction.UP);
    }
}
