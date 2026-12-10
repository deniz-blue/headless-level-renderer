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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class ServerPlayerGameTests {
    private ServerPlayerGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200, batch = "serverPlayers")
    public static void levelPictureShowsPlayerOnServer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos spot = helper.absolutePos(new BlockPos(3, GameTestSupport.FLOOR_LAYER + 1, 4));
        CameraPose pose = new CameraPose(spot.getX() + 0.5, spot.getY() + 1.6, spot.getZ() - 2.5, 0.0F, 10.0F);
        AtomicReference<CompletableFuture<Image>> empty = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> withPlayer = new AtomicReference<>();
        AtomicReference<ServerPlayer> player = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> empty.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, empty.get(), "picture without the player"))
            .thenExecute(() -> {
                player.set(helper.makeMockServerPlayerInLevel());
                player.get().teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
                player.get().setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            })
            .thenIdle(5)
            .thenExecute(() -> withPlayer.set(GameTestSupport.pictureOf(level, pose, 64, 36)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, withPlayer.get(), "picture with the player"))
            .thenExecute(() -> {
                level.getServer().getPlayerList().remove(player.get());
                helper.assertFalse(Arrays.equals(empty.get().join().rgba(), withPlayer.get().join().rgba()), "the player on the server is not drawn");
            })
            .thenSucceed();
    }
}
