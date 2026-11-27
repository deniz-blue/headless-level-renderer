package blue.deniz.headlessrenderer.server.mcp;

import static blue.deniz.headlessrenderer.server.mcp.InputSchema.arrayOf;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.bool;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.integer;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.number;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.string;

import blue.deniz.headlessrenderer.server.LevelPictureQueue.Batch;
import blue.deniz.headlessrenderer.server.LevelPictureQueue.Picture;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

final class PictureTools {
    private static final int DEFAULT_WIDTH = 640;
    private static final int DEFAULT_HEIGHT = 360;
    private static final int MAX_SIZE = 1920;
    private static final int MAX_BATCH = 10_000;
    private static final long PICTURE_TIMEOUT_SECONDS = 120;
    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private PictureTools() {
    }

    static List<McpTool> tools(ToolContext context) {
        return List.of(
            new McpTool("take_picture", "Render one picture of the world's blocks (no entities yet) from a bot's eyes or from a camera, and return it as an image. Give bot, or x y z yaw pitch.",
                cameraSchema().build(), arguments -> picture(context, arguments)),
            new McpTool("take_pictures_to_folder", "Render many pictures into a new folder and return the folder and file paths. With wait false it returns at once and the files appear as they finish.",
                InputSchema.object().required("name", string("folder name prefix, letters, digits, - and _"))
                    .required("cameras", arrayOf("one camera per picture", cameraSchema().build()))
                    .optional("wait", bool("return only when every picture is written, default false")).build(),
                arguments -> folder(context, arguments))
        );
    }

    private static InputSchema cameraSchema() {
        return InputSchema.object().optional("bot", string("take the camera from this bot's eyes"))
            .optional("x", number("camera x")).optional("y", number("camera y")).optional("z", number("camera z"))
            .optional("yaw", number("degrees, 0 faces +z (south)")).optional("pitch", number("degrees, -90 up, 90 down"))
            .optional("width", integer("pixels, default " + DEFAULT_WIDTH, 1, MAX_SIZE)).optional("height", integer("pixels, default " + DEFAULT_HEIGHT, 1, MAX_SIZE));
    }

    private static CompletableFuture<ToolResult> picture(ToolContext context, ToolArguments arguments) {
        Path file = picturesFolder(context).resolve("mcp").resolve(LocalDateTime.now().format(FILE_NAME) + ".png");
        Batch batch = new Batch(file.toString(), 1);
        return context.onServerThread(() -> {
            context.pictures().add(context.server(), List.of(camera(context, arguments, file, batch)));
            return batch.done();
        }).thenCompose(done -> done).orTimeout(PICTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS).thenApply(done -> {
            if (done.failed().get() > 0) throw new ToolFailure("the picture failed to render; read_server_log has the error");
            return ToolResult.pngWithText(readBytes(file), file.toString());
        });
    }

    private static CompletableFuture<ToolResult> folder(ToolContext context, ToolArguments arguments) {
        String name = arguments.string("name");
        if (!name.matches("[A-Za-z0-9_-]{1,64}")) throw new ToolFailure("name is 1 to 64 letters, digits, - or _");
        List<ToolArguments> cameras = arguments.objects("cameras");
        if (cameras.isEmpty() || cameras.size() > MAX_BATCH) throw new ToolFailure("cameras holds 1 to " + MAX_BATCH + " cameras");
        Path folder = picturesFolder(context).resolve(name + "-" + LocalDateTime.now().format(FILE_NAME));
        Batch batch = new Batch(folder.toString(), cameras.size());
        CompletableFuture<List<String>> queued = context.onServerThread(() -> {
            List<Picture> pictures = new ArrayList<>();
            for (int index = 0; index < cameras.size(); index++) pictures.add(camera(context, cameras.get(index), folder.resolve("%05d.png".formatted(index + 1)), batch));
            context.pictures().add(context.server(), pictures);
            return pictures.stream().map(picture -> picture.file().toString()).toList();
        });
        boolean wait = arguments.optionalBoolean("wait").orElse(false);
        return queued.thenCompose(paths -> (wait ? batch.done().thenApply(done -> done.failed().get()) : CompletableFuture.completedFuture(0))
            .thenApply(failed -> ToolResult.json(Map.of("folder", folder.toString(), "paths", paths, "finished", wait, "failed", failed))));
    }

    private static Picture camera(ToolContext context, ToolArguments camera, Path file, Batch batch) {
        int width = camera.optionalInteger("width", 1, MAX_SIZE).orElse(DEFAULT_WIDTH);
        int height = camera.optionalInteger("height", 1, MAX_SIZE).orElse(DEFAULT_HEIGHT);
        if (camera.has("bot")) {
            ServerPlayer player = ToolContext.bot(camera.string("bot")).player();
            return new Picture(player.serverLevel(), player.getEyePosition(), player.getYRot(), player.getXRot(), width, height, file, batch);
        }
        Vec3 position = new Vec3(camera.number("x"), camera.number("y"), camera.number("z"));
        float pitch = (float) camera.optionalNumber("pitch").orElse(0.0).doubleValue();
        if (Math.abs(pitch) > 90.0F) throw new ToolFailure("pitch is -90 to 90");
        return new Picture(context.server().overworld(), position, (float) camera.number("yaw"), pitch, width, height, file, batch);
    }

    private static Path picturesFolder(ToolContext context) {
        return context.server().getServerDirectory().resolve("level-pictures").toAbsolutePath();
    }

    private static byte[] readBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
