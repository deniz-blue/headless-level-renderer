package lt.tsx.headlessmc.tests;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.chat.Chat;
import lt.tsx.headlessmc.chat.ChatReceived;
import lt.tsx.headlessmc.chat.Command;
import lt.tsx.headlessmc.packets.PacketReceived;
import lt.tsx.headlessmc.packets.SendPacket;
import lt.tsx.headlessmc.packets.SendRawPacket;
import lt.tsx.headlessmc.render.Picture;

public final class ContractChecks {
    private static final int PICTURE_WIDTH = 64;
    private static final int PICTURE_HEIGHT = 36;

    private ContractChecks() {
    }

    public static List<ContractCheck> all() {
        return List.of(
            new ContractCheck("registered_types", ContractChecks::registeredTypes),
            new ContractCheck("use_item_on_places_block", ContractChecks::useItemOnPlacesBlock),
            new ContractCheck("command_answers_in_chat", ContractChecks::commandAnswersInChat),
            new ContractCheck("chat_comes_back", ContractChecks::chatComesBack),
            new ContractCheck("system_chat_decodes", ContractChecks::systemChatDecodes),
            new ContractCheck("raw_chat_command", ContractChecks::rawChatCommand),
            new ContractCheck("picture_from_eyes", ContractChecks::pictureFromEyes)
        );
    }

    private static void registeredTypes(Session session, Stage stage) {
        Registered registered = session.registered();
        require(registered.actions().containsAll(Set.of(SendPacket.class, SendRawPacket.class, Chat.class, Command.class)), "actions " + registered.actions());
        require(registered.keys().contains(Picture.class), "keys " + registered.keys());
        require(registered.events().containsAll(Set.of(PacketReceived.class, ChatReceived.class)), "events " + registered.events());
    }

    private static void useItemOnPlacesBlock(Session session, Stage stage) throws Exception {
        JsonObject blockPos = position(stage.floorX(), stage.floorY(), stage.floorZ());
        JsonObject location = new JsonObject();
        location.addProperty("x", stage.floorX() + 0.5);
        location.addProperty("y", stage.floorY() + 1.0);
        location.addProperty("z", stage.floorZ() + 0.5);
        JsonObject blockHit = new JsonObject();
        blockHit.add("location", location);
        blockHit.addProperty("direction", "UP");
        blockHit.add("blockPos", blockPos);
        blockHit.addProperty("miss", false);
        blockHit.addProperty("inside", false);
        JsonObject fields = new JsonObject();
        fields.add("blockHit", blockHit);
        fields.addProperty("hand", "MAIN_HAND");
        fields.addProperty("sequence", 1);
        JsonObject placed = position(stage.floorX(), stage.floorY() + 1, stage.floorZ());
        PacketReceived update = EventWait.after(session, PacketReceived.class,
            packet -> packet.name().equals("minecraft:block_update") && placed.equals(packet.fields().get("pos")),
            () -> sent(session.perform(new SendPacket("minecraft:use_item_on", fields))));
        String block = update.fields().getAsJsonObject("blockState").get("Name").getAsString();
        require(block.equals("minecraft:stone"), "block update shows " + block);
    }

    private static void commandAnswersInChat(Session session, Stage stage) throws Exception {
        EventWait.after(session, ChatReceived.class, chat -> chat.text().startsWith("There are"), () -> sent(session.perform(new Command("/list"))));
    }

    private static void chatComesBack(Session session, Stage stage) throws Exception {
        String text = "contract check " + System.nanoTime();
        ChatReceived chat = EventWait.after(session, ChatReceived.class, received -> received.text().contains(text), () -> sent(session.perform(new Chat(text))));
        require(chat.sender().isPresent(), "player chat arrived without a sender");
    }

    private static void systemChatDecodes(Session session, Stage stage) throws Exception {
        PacketReceived packet = EventWait.after(session, PacketReceived.class,
            received -> received.name().equals("minecraft:system_chat") && received.fields().getAsJsonObject("content").has("translate"),
            () -> sent(session.perform(new Command("list"))));
        String translate = packet.fields().getAsJsonObject("content").get("translate").getAsString();
        require(translate.equals("commands.list.players"), "system chat translate key " + translate);
        require(!packet.fields().get("overlay").getAsBoolean(), "system chat overlay is true");
    }

    private static void rawChatCommand(Session session, Stage stage) throws Exception {
        byte[] command = "list".getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[command.length + 1];
        body[0] = (byte) command.length;
        System.arraycopy(command, 0, body, 1, command.length);
        EventWait.after(session, ChatReceived.class, chat -> chat.text().startsWith("There are"),
            () -> sent(session.perform(new SendRawPacket("minecraft:chat_command", body))));
    }

    private static void pictureFromEyes(Session session, Stage stage) {
        Image image = session.read(new Picture(Optional.empty(), PICTURE_WIDTH, PICTURE_HEIGHT, Optional.empty()));
        require(image.width() == PICTURE_WIDTH && image.height() == PICTURE_HEIGHT, "picture is " + image.width() + "x" + image.height());
        Set<Integer> colors = new HashSet<>();
        byte[] rgba = image.rgba();
        for (int at = 0; at < rgba.length; at += 4) {
            colors.add((rgba[at] & 0xFF) << 16 | (rgba[at + 1] & 0xFF) << 8 | rgba[at + 2] & 0xFF);
        }
        require(colors.size() >= 2, "picture has " + colors.size() + " colors");
    }

    private static JsonObject position(int x, int y, int z) {
        JsonObject position = new JsonObject();
        position.addProperty("x", x);
        position.addProperty("y", y);
        position.addProperty("z", z);
        return position;
    }

    private static void sent(CompletionStage<Void> stage) throws Exception {
        stage.toCompletableFuture().get(EventWait.TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
    }

    private static void require(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }
}
