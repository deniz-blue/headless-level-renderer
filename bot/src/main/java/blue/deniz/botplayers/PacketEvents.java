package blue.deniz.botplayers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.world.item.ItemStack;

final class PacketEvents {
    private PacketEvents() {
    }

    static BotEvent toEvent(Packet<?> packet, long serverTick) {
        String type = packet.type().id().getPath();
        Map<String, Object> fields = switch (packet) {
            case ClientboundPlayerChatPacket chat -> chatFields(chat);
            case ClientboundDisguisedChatPacket disguised -> Map.of("text", disguised.message().getString());
            case ClientboundSystemChatPacket system -> Map.of("text", system.content().getString(), "overlay", system.overlay());
            case ClientboundPlayerInfoUpdatePacket update -> tabUpdateFields(update);
            case ClientboundPlayerInfoRemovePacket remove -> Map.of("players", remove.profileIds().stream().map(Object::toString).toList());
            case ClientboundSetTitleTextPacket title -> Map.of("text", title.text().getString());
            case ClientboundSetSubtitleTextPacket subtitle -> Map.of("text", subtitle.text().getString());
            case ClientboundSetActionBarTextPacket actionBar -> Map.of("text", actionBar.text().getString());
            case ClientboundSoundPacket sound -> soundFields(sound);
            case ClientboundLevelParticlesPacket particles -> particleFields(particles);
            case ClientboundBlockUpdatePacket block -> Map.of(
                "x", block.getPos().getX(), "y", block.getPos().getY(), "z", block.getPos().getZ(),
                "block", BuiltInRegistries.BLOCK.getKey(block.getBlockState().getBlock()).toString()
            );
            case ClientboundSectionBlocksUpdatePacket section -> sectionFields(section);
            case ClientboundContainerSetContentPacket content -> contentFields(content);
            case ClientboundContainerSetSlotPacket slot -> slotFields(slot);
            case ClientboundOpenScreenPacket screen -> Map.of(
                "container", screen.getContainerId(), "menu", BuiltInRegistries.MENU.getKey(screen.getType()).toString(), "title", screen.getTitle().getString()
            );
            case ClientboundSetHealthPacket health -> Map.of("health", health.getHealth(), "food", health.getFood(), "saturation", health.getSaturation());
            case ClientboundSetExperiencePacket xp -> Map.of("progress", xp.getExperienceProgress(), "total", xp.getTotalExperience(), "level", xp.getExperienceLevel());
            case ClientboundDisconnectPacket disconnect -> Map.of("reason", disconnect.reason().getString());
            case ClientboundLoginDisconnectPacket disconnect -> Map.of("reason", disconnect.getReason().getString());
            case ClientboundCustomPayloadPacket custom -> Map.of("channel", custom.payload().type().id().toString());
            default -> Map.of();
        };
        return new BotEvent(serverTick, type, fields);
    }

    private static Map<String, Object> chatFields(ClientboundPlayerChatPacket chat) {
        Component shown = chat.unsignedContent();
        String text = shown != null ? shown.getString() : chat.body().content();
        return Map.of("text", text, "sender", chat.sender().toString());
    }

    private static Map<String, Object> tabUpdateFields(ClientboundPlayerInfoUpdatePacket update) {
        List<Object> players = new ArrayList<>();
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : update.entries()) {
            Map<String, Object> player = new LinkedHashMap<>();
            player.put("id", entry.profileId().toString());
            if (update.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) player.put("name", entry.profile().getName());
            if (update.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED)) player.put("listed", entry.listed());
            if (update.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY)) player.put("latency", entry.latency());
            if (update.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE)) player.put("gameMode", entry.gameMode().getName());
            players.add(player);
        }
        return Map.of("actions", update.actions().stream().map(Enum::name).toList(), "players", players);
    }

    private static Map<String, Object> soundFields(ClientboundSoundPacket sound) {
        return Map.of(
            "sound", sound.getSound().value().getLocation().toString(), "source", sound.getSource().getName(),
            "x", sound.getX(), "y", sound.getY(), "z", sound.getZ(), "volume", sound.getVolume(), "pitch", sound.getPitch()
        );
    }

    private static Map<String, Object> particleFields(ClientboundLevelParticlesPacket particles) {
        return Map.of(
            "particle", BuiltInRegistries.PARTICLE_TYPE.getKey(particles.getParticle().getType()).toString(),
            "x", particles.getX(), "y", particles.getY(), "z", particles.getZ(), "count", particles.getCount()
        );
    }

    private static Map<String, Object> sectionFields(ClientboundSectionBlocksUpdatePacket section) {
        List<Object> changes = new ArrayList<>();
        section.runUpdates((pos, state) -> changes.add(Map.of(
            "x", pos.getX(), "y", pos.getY(), "z", pos.getZ(), "block", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString()
        )));
        return Map.of("changes", changes);
    }

    private static Map<String, Object> contentFields(ClientboundContainerSetContentPacket content) {
        List<Object> items = new ArrayList<>();
        for (int slot = 0; slot < content.getItems().size(); slot++) {
            ItemStack stack = content.getItems().get(slot);
            if (!stack.isEmpty()) items.add(Map.of("slot", slot, "item", itemId(stack), "count", stack.getCount()));
        }
        return Map.of("container", content.getContainerId(), "stateId", content.getStateId(), "items", items);
    }

    private static Map<String, Object> slotFields(ClientboundContainerSetSlotPacket slot) {
        return Map.of(
            "container", slot.getContainerId(), "stateId", slot.getStateId(), "slot", slot.getSlot(),
            "item", itemId(slot.getItem()), "count", slot.getItem().getCount()
        );
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
}
