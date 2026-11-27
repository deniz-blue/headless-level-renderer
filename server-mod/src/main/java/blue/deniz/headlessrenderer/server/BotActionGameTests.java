package blue.deniz.headlessrenderer.server;

import static blue.deniz.headlessrenderer.server.GameTestBots.FLOOR_LAYER;

import blue.deniz.botplayers.BotPlayer;
import blue.deniz.botplayers.MovementInput;
import blue.deniz.botplayers.PlayerState;
import blue.deniz.botplayers.PlayerStateField;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("headlessrendererserver")
@PrefixGameTestTemplate(false)
public final class BotActionGameTests {
    private static final BlockPos BESIDE_BOT = new BlockPos(2, FLOOR_LAYER + 1, 1);

    private BotActionGameTests() {
    }

    private static void holdInSelectedSlot(BotPlayer bot, ItemStack stack) {
        bot.player().getInventory().setItem(bot.player().getInventory().selected, stack);
    }

    private static boolean sawEvent(BotPlayer bot, String type, String textStart) {
        return bot.events(0, 4096).events().stream()
            .anyMatch(event -> event.type().equals(type) && String.valueOf(event.fields().get("text")).startsWith(textStart));
    }

    @GameTest(template = "bot_arena")
    public static void dropsSelectedItem(GameTestHelper helper) {
        CompletableFuture<BotPlayer> spawned = GameTestBots.spawnOnFloor(helper, "gt_dropper", 1.5, 1.5);
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                holdInSelectedSlot(spawned.join(), new ItemStack(Items.STONE, 3));
                spawned.join().actions().dropSelectedItem(true);
            })
            .thenWaitUntil(() -> helper.assertItemEntityPresent(Items.STONE, new BlockPos(1, FLOOR_LAYER + 1, 1), 4.0))
            .thenSucceed();
    }

    @GameTest(template = "bot_arena")
    public static void attacksEntity(GameTestHelper helper) {
        CompletableFuture<BotPlayer> spawned = GameTestBots.spawnOnFloor(helper, "gt_attacker", 1.5, 1.5);
        Pig[] pig = new Pig[1];
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                pig[0] = helper.spawnWithNoFreeWill(EntityType.PIG, BESIDE_BOT);
                holdInSelectedSlot(spawned.join(), new ItemStack(Items.NETHERITE_SWORD));
                spawned.join().actions().attack(pig[0]);
            })
            .thenWaitUntil(() -> helper.assertTrue(pig[0].getHealth() < pig[0].getMaxHealth(), "the pig took no damage"))
            .thenSucceed();
    }

    @GameTest(template = "bot_arena")
    public static void chatsAndRunsCommands(GameTestHelper helper) {
        CompletableFuture<BotPlayer> spawned = GameTestBots.spawnOnFloor(helper, "gt_talker", 1.5, 1.5);
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                spawned.join().actions().chat("hello from the bot");
                spawned.join().actions().command("list");
            })
            .thenWaitUntil(() -> {
                helper.assertTrue(sawEvent(spawned.join(), "player_chat", "hello from the bot"), "no chat event");
                helper.assertTrue(sawEvent(spawned.join(), "system_chat", "There are"), "no command output event");
            })
            .thenSucceed();
    }

    @GameTest(template = "bot_arena")
    public static void movesItemsOutOfAChest(GameTestHelper helper) {
        CompletableFuture<BotPlayer> spawned = GameTestBots.spawnOnFloor(helper, "gt_looter", 1.5, 1.5);
        helper.setBlock(BESIDE_BOT, Blocks.CHEST);
        helper.<ChestBlockEntity>getBlockEntity(BESIDE_BOT).setItem(0, new ItemStack(Items.DIAMOND, 5));
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                spawned.join().player().getInventory().clearContent();
                spawned.join().actions().useItemOnBlock(InteractionHand.MAIN_HAND, helper.absolutePos(BESIDE_BOT), Direction.WEST);
            })
            .thenWaitUntil(() -> helper.assertTrue(openContainer(spawned.join()) != null, "the chest did not open"))
            .thenExecute(() -> spawned.join().actions().clickContainerSlot(0, 0, ClickType.QUICK_MOVE))
            .thenWaitUntil(() -> helper.assertTrue(spawned.join().player().getInventory().countItem(Items.DIAMOND) == 5, "the diamonds did not move"))
            .thenExecute(() -> spawned.join().actions().closeContainer())
            .thenWaitUntil(() -> helper.assertTrue(openContainer(spawned.join()) == null, "the chest did not close"))
            .thenSucceed();
    }

    private static PlayerState.OpenContainer openContainer(BotPlayer bot) {
        return bot.state(Set.of(PlayerStateField.OPEN_CONTAINER)).openContainer();
    }

    @GameTest(template = "bot_arena")
    public static void sneaksAndSprints(GameTestHelper helper) {
        CompletableFuture<BotPlayer> spawned = GameTestBots.spawnOnFloor(helper, "gt_runner", 1.5, 1.5);
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> spawned.join().setMovement(new MovementInput(0.0F, 0.0F, false, true, false, 0.0F, 0.0F)))
            .thenWaitUntil(() -> helper.assertTrue(spawned.join().player().isShiftKeyDown(), "the bot is not sneaking"))
            .thenExecute(() -> spawned.join().setMovement(new MovementInput(1.0F, 0.0F, false, false, true, 0.0F, 0.0F)))
            .thenWaitUntil(() -> helper.assertTrue(spawned.join().player().isSprinting() && !spawned.join().player().isShiftKeyDown(), "the bot is not sprinting"))
            .thenSucceed();
    }

    @GameTest(template = "bot_arena")
    public static void respawnsAfterDying(GameTestHelper helper) {
        CompletableFuture<BotPlayer> spawned = GameTestBots.spawnOnFloor(helper, "gt_mortal", 1.5, 1.5);
        ServerPlayer[] before = new ServerPlayer[1];
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                before[0] = spawned.join().player();
                before[0].kill();
            })
            .thenWaitUntil(() -> helper.assertTrue(before[0].isDeadOrDying(), "the bot did not die"))
            .thenExecute(() -> spawned.join().actions().respawn())
            .thenWaitUntil(() -> {
                ServerPlayer after = spawned.join().player();
                helper.assertTrue(after != before[0], "the bot has the same player object");
                helper.assertTrue(after.isAlive() && after.getHealth() == after.getMaxHealth(), "the bot is not alive at full health");
            })
            .thenSucceed();
    }
}
