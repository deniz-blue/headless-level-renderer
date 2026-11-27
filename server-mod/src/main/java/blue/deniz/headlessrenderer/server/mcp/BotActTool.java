package blue.deniz.headlessrenderer.server.mcp;

import static blue.deniz.headlessrenderer.server.mcp.InputSchema.arrayOf;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.bool;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.integer;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.oneOf;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.string;

import blue.deniz.botplayers.BotActions;
import blue.deniz.botplayers.BotPlayer;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.ClickType;

final class BotActTool {
    private static final int TICK_ENDS_FOR_PACKETS_TO_ARRIVE = 2;
    private static final List<String> ACTIONS = List.of(
        "use_item_on_block", "use_item", "attack", "swing", "select_slot", "click_slot", "close_container", "drop", "chat", "command", "respawn"
    );
    private static final List<String> CLICK_TYPES = Arrays.stream(ClickType.values()).map(type -> type.name().toLowerCase(Locale.ROOT)).toList();
    private static final List<String> FACES = Arrays.stream(Direction.values()).map(Direction::getName).toList();

    private BotActTool() {
    }

    static McpTool tool(ToolContext context) {
        return new McpTool("act_as_bot",
            "Send a list of actions as the bot's own packets, in order, in one call; the server applies its normal checks (reach, permissions, cooldowns). "
                + "All actions are checked before any is sent. Returns after the server has handled them (two tick ends later). Look direction comes from set_bot_movement.",
            InputSchema.object().required("bot", string("bot name")).required("actions", arrayOf("actions in order", actionSchema())).build(),
            arguments -> context.onServerThread(() -> sendAll(arguments))
                .thenCompose(sent -> context.untilTickEnd(TICK_ENDS_FOR_PACKETS_TO_ARRIVE, () -> true).thenApply(ignored -> ToolResult.text("sent " + sent + " actions"))));
    }

    private static JsonObject actionSchema() {
        return InputSchema.object()
            .required("type", oneOf("use_item_on_block: right-click a block face (place, open a chest, press a button). use_item: right-click in the air. "
                + "attack: hit entity_id. select_slot: hotbar slot 0-8. click_slot: click a slot of the open container (or the inventory when none is open). "
                + "drop: drop the selected item. chat: send text. command: run a command without the slash, with the bot's own permissions. respawn: after death.", ACTIONS))
            .optional("x", integer("block x for use_item_on_block", Integer.MIN_VALUE, Integer.MAX_VALUE))
            .optional("y", integer("block y for use_item_on_block", Integer.MIN_VALUE, Integer.MAX_VALUE))
            .optional("z", integer("block z for use_item_on_block", Integer.MIN_VALUE, Integer.MAX_VALUE))
            .optional("face", oneOf("clicked face for use_item_on_block, default up; a placed block goes on this side", FACES))
            .optional("off_hand", bool("use the off hand instead of the main hand"))
            .optional("entity_id", integer("entity id for attack (from read_bot_state nearby_entities)", Integer.MIN_VALUE, Integer.MAX_VALUE))
            .optional("slot", integer("slot for select_slot (0-8) or click_slot (container slot index)", -999, 1000))
            .optional("button", integer("mouse button for click_slot: 0 left, 1 right; the hotbar slot for swap", 0, 40))
            .optional("click", oneOf("click type for click_slot, default pickup; quick_move is shift-click", CLICK_TYPES))
            .optional("whole_stack", bool("drop the whole stack"))
            .optional("text", string("chat text or command without the slash"))
            .build();
    }

    private static int sendAll(ToolArguments arguments) {
        BotPlayer bot = ToolContext.bot(arguments.string("bot"));
        List<ToolArguments> actions = arguments.objects("actions");
        if (actions.isEmpty()) throw new ToolFailure("actions is empty");
        List<Consumer<BotActions>> parsed = actions.stream().map(action -> parse(bot, action)).toList();
        parsed.forEach(action -> action.accept(bot.actions()));
        return parsed.size();
    }

    private static Consumer<BotActions> parse(BotPlayer bot, ToolArguments action) {
        InteractionHand hand = action.optionalBoolean("off_hand").orElse(false) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        String type = action.string("type");
        return switch (type) {
            case "use_item_on_block" -> useItemOnBlock(action, hand);
            case "use_item" -> actions -> actions.useItem(hand);
            case "attack" -> attack(bot, action.integer("entity_id", Integer.MIN_VALUE, Integer.MAX_VALUE));
            case "swing" -> actions -> actions.swing(hand);
            case "select_slot" -> selectSlot(action.integer("slot", 0, 8));
            case "click_slot" -> clickSlot(action);
            case "close_container" -> BotActions::closeContainer;
            case "drop" -> dropSelected(action.optionalBoolean("whole_stack").orElse(false));
            case "chat" -> chat(action.string("text"));
            case "command" -> command(action.string("text"));
            case "respawn" -> BotActions::respawn;
            default -> throw new ToolFailure("unknown action " + type + "; actions are " + ACTIONS);
        };
    }

    private static Consumer<BotActions> useItemOnBlock(ToolArguments action, InteractionHand hand) {
        BlockPos block = new BlockPos(action.integer("x", Integer.MIN_VALUE, Integer.MAX_VALUE), action.integer("y", Integer.MIN_VALUE, Integer.MAX_VALUE), action.integer("z", Integer.MIN_VALUE, Integer.MAX_VALUE));
        String faceName = action.optionalString("face").orElse("up");
        Direction face = Direction.byName(faceName);
        if (face == null) throw new ToolFailure("unknown face " + faceName + "; faces are " + FACES);
        return actions -> actions.useItemOnBlock(hand, block, face);
    }

    private static Consumer<BotActions> attack(BotPlayer bot, int entityId) {
        Entity target = bot.player().serverLevel().getEntity(entityId);
        if (target == null) throw new ToolFailure("no entity with id " + entityId + " in the bot's dimension");
        return actions -> actions.attack(target);
    }

    private static Consumer<BotActions> selectSlot(int slot) {
        return actions -> actions.selectHotbarSlot(slot);
    }

    private static Consumer<BotActions> clickSlot(ToolArguments action) {
        int slot = action.integer("slot", -999, 1000);
        int button = action.optionalInteger("button", 0, 40).orElse(0);
        String clickName = action.optionalString("click").orElse("pickup");
        if (!CLICK_TYPES.contains(clickName)) throw new ToolFailure("unknown click " + clickName + "; clicks are " + CLICK_TYPES);
        ClickType click = ClickType.valueOf(clickName.toUpperCase(Locale.ROOT));
        return actions -> actions.clickContainerSlot(slot, button, click);
    }

    private static Consumer<BotActions> dropSelected(boolean wholeStack) {
        return actions -> actions.dropSelectedItem(wholeStack);
    }

    private static Consumer<BotActions> chat(String text) {
        return actions -> actions.chat(text);
    }

    private static Consumer<BotActions> command(String text) {
        String withoutSlash = text.startsWith("/") ? text.substring(1) : text;
        return actions -> actions.command(withoutSlash);
    }
}
