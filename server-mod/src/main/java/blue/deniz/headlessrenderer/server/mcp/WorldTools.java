package blue.deniz.headlessrenderer.server.mcp;

import static blue.deniz.headlessrenderer.server.mcp.InputSchema.bool;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.integer;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.string;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

final class WorldTools {
    private static final int MAX_BLOCKS = 32_768;
    private static final int COORDINATE = 30_000_000;

    private WorldTools() {
    }

    static List<McpTool> tools(ToolContext context) {
        return List.of(
            new McpTool("read_blocks", "Block states in a box (corners inclusive, at most " + MAX_BLOCKS + " blocks) in the overworld. Answers a palette of states and blocks as [x, y, z, palette index]; air is left out unless include_air.",
                corners().optional("include_air", bool("also list air blocks")).build(),
                arguments -> context.onServerThread(() -> ToolResult.json(blocks(context.server().overworld(), arguments)))),
            new McpTool("read_nbt", "NBT (as SNBT text) of an entity, by numeric id, UUID or player name, or of the block entity at x y z in the overworld.",
                InputSchema.object().optional("entity", string("entity id as text (\"42\"), UUID, or player or bot name"))
                    .optional("x", integer("block entity x", -COORDINATE, COORDINATE)).optional("y", integer("block entity y", -COORDINATE, COORDINATE))
                    .optional("z", integer("block entity z", -COORDINATE, COORDINATE)).build(),
                arguments -> context.onServerThread(() -> ToolResult.text(nbt(context.server(), arguments).toString())))
        );
    }

    private static InputSchema corners() {
        InputSchema schema = InputSchema.object();
        for (String corner : List.of("x1", "y1", "z1", "x2", "y2", "z2")) schema.required(corner, integer("corner coordinate", -COORDINATE, COORDINATE));
        return schema;
    }

    private static Map<String, Object> blocks(ServerLevel level, ToolArguments arguments) {
        BlockPos a = corner(arguments, "1");
        BlockPos b = corner(arguments, "2");
        BlockPos min = BlockPos.min(a, b);
        BlockPos max = BlockPos.max(a, b);
        long volume = (long) (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1);
        if (volume > MAX_BLOCKS) throw new ToolFailure("the box holds " + volume + " blocks; the most is " + MAX_BLOCKS);
        boolean includeAir = arguments.optionalBoolean("include_air").orElse(false);
        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        List<int[]> blocks = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(min, max)) {
            BlockState state = level.getBlockState(position);
            if (state.isAir() && !includeAir) continue;
            int index = palette.computeIfAbsent(state, ignored -> palette.size());
            blocks.add(new int[] {position.getX(), position.getY(), position.getZ(), index});
        }
        return Map.of("palette", palette.keySet().stream().map(BlockStateParser::serialize).toList(), "blocks", blocks);
    }

    private static BlockPos corner(ToolArguments arguments, String suffix) {
        return new BlockPos(
            arguments.integer("x" + suffix, -COORDINATE, COORDINATE), arguments.integer("y" + suffix, -COORDINATE, COORDINATE), arguments.integer("z" + suffix, -COORDINATE, COORDINATE)
        );
    }

    private static CompoundTag nbt(MinecraftServer server, ToolArguments arguments) {
        if (arguments.has("entity")) return entity(server, arguments.string("entity")).saveWithoutId(new CompoundTag());
        BlockPos position = new BlockPos(
            arguments.integer("x", -COORDINATE, COORDINATE), arguments.integer("y", -COORDINATE, COORDINATE), arguments.integer("z", -COORDINATE, COORDINATE)
        );
        BlockEntity blockEntity = server.overworld().getBlockEntity(position);
        if (blockEntity == null) throw new ToolFailure("no block entity at " + position.toShortString());
        return blockEntity.saveWithFullMetadata(server.registryAccess());
    }

    private static Entity entity(MinecraftServer server, String reference) {
        Entity player = server.getPlayerList().getPlayerByName(reference);
        if (player != null) return player;
        for (ServerLevel level : server.getAllLevels()) {
            Entity found = reference.matches("-?\\d+") ? level.getEntity(Integer.parseInt(reference)) : level.getEntity(parseUuid(reference));
            if (found != null) return found;
        }
        throw new ToolFailure("no entity " + reference);
    }

    private static UUID parseUuid(String reference) {
        try {
            return UUID.fromString(reference);
        } catch (IllegalArgumentException e) {
            throw new ToolFailure("entity is a number, a UUID or a player name: " + reference);
        }
    }
}
