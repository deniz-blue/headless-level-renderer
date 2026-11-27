package blue.deniz.botplayers;

import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.time.Instant;
import java.util.BitSet;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class BotActions {
    private final BotPlayer bot;
    private final AtomicInteger blockChangeSequence = new AtomicInteger();

    BotActions(BotPlayer bot) {
        this.bot = bot;
    }

    public void useItemOnBlock(InteractionHand hand, BlockPos block, Direction face) {
        Vec3 hit = Vec3.atCenterOf(block).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        useItemOnBlock(hand, new BlockHitResult(hit, face, block, false));
    }

    public void useItemOnBlock(InteractionHand hand, BlockHitResult hit) {
        send(new ServerboundUseItemOnPacket(hand, hit, blockChangeSequence.incrementAndGet()));
    }

    public void useItem(InteractionHand hand) {
        ServerPlayer player = bot.player();
        send(new ServerboundUseItemPacket(hand, blockChangeSequence.incrementAndGet(), player.getYRot(), player.getXRot()));
    }

    public void attack(Entity target) {
        send(ServerboundInteractPacket.createAttackPacket(target, bot.player().isShiftKeyDown()));
    }

    public void swing(InteractionHand hand) {
        send(new ServerboundSwingPacket(hand));
    }

    public void selectHotbarSlot(int slot) {
        send(new ServerboundSetCarriedItemPacket(slot));
    }

    public void clickContainerSlot(int slot, int button, ClickType type) {
        AbstractContainerMenu menu = bot.player().containerMenu;
        ItemStack carried = menu.getCarried();
        send(new ServerboundContainerClickPacket(menu.containerId, menu.getStateId(), slot, button, type, carried, Int2ObjectMaps.emptyMap()));
    }

    public void closeContainer() {
        send(new ServerboundContainerClosePacket(bot.player().containerMenu.containerId));
    }

    public void dropSelectedItem(boolean wholeStack) {
        ServerboundPlayerActionPacket.Action action = wholeStack ? ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS : ServerboundPlayerActionPacket.Action.DROP_ITEM;
        send(new ServerboundPlayerActionPacket(action, BlockPos.ZERO, Direction.DOWN));
    }

    public void chat(String message) {
        send(new ServerboundChatPacket(message, Instant.now(), 0L, null, new LastSeenMessages.Update(0, new BitSet())));
    }

    public void command(String command) {
        send(new ServerboundChatCommandPacket(command));
    }

    public void respawn() {
        send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
    }

    private void send(Packet<ServerGamePacketListener> packet) {
        bot.channel().requireServerThread();
        bot.send(packet);
    }
}
