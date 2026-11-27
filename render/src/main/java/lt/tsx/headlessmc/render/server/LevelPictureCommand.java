package lt.tsx.headlessmc.render.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import lt.tsx.headlessmc.render.Camera;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class LevelPictureCommand {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int DEFAULT_WIDTH = 1280;
    private static final int DEFAULT_HEIGHT = 720;
    private static final int MAX_SIZE = 4096;
    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private LevelPictureCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, PictureQueue queue) {
        dispatcher.register(Commands.literal("levelpicture")
            .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .then(Commands.argument("position", Vec3Argument.vec3(false))
                .then(Commands.argument("yaw", FloatArgumentType.floatArg())
                    .then(Commands.argument("pitch", FloatArgumentType.floatArg(-90.0F, 90.0F))
                        .executes(context -> queuePicture(queue, context, DEFAULT_WIDTH, DEFAULT_HEIGHT))
                        .then(Commands.argument("width", IntegerArgumentType.integer(1, MAX_SIZE))
                            .then(Commands.argument("height", IntegerArgumentType.integer(1, MAX_SIZE))
                                .executes(context -> queuePicture(
                                    queue, context, IntegerArgumentType.getInteger(context, "width"), IntegerArgumentType.getInteger(context, "height")
                                ))))))));
        dispatcher.register(Commands.literal("levelpictures")
            .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .then(Commands.argument("cameras", StringArgumentType.string())
                .executes(context -> queueCameraFile(queue, context, StringArgumentType.getString(context, "cameras")))));
    }

    private static int queuePicture(PictureQueue queue, CommandContext<CommandSourceStack> context, int width, int height) {
        CommandSourceStack source = context.getSource();
        Path picture = picturesFolder(source).resolve(LocalDateTime.now().format(FILE_NAME) + ".png");
        Vec3 position = Vec3Argument.getVec3(context, "position");
        Camera camera = new Camera(position.x, position.y, position.z, FloatArgumentType.getFloat(context, "yaw"), FloatArgumentType.getFloat(context, "pitch"));
        writeBatch(picture.toString(), List.of(queue.add(source.getLevel(), camera, width, height, image -> write(image, picture))));
        source.sendSuccess(() -> Component.literal(picture.toString()), false);
        return 1;
    }

    private static int queueCameraFile(PictureQueue queue, CommandContext<CommandSourceStack> context, String name) {
        CommandSourceStack source = context.getSource();
        Path camerasFolder = source.getServer().getServerDirectory().resolve("level-picture-cameras").toAbsolutePath().normalize();
        Path cameras = camerasFolder.resolve(name).normalize();
        if (!camerasFolder.equals(cameras.getParent())) {
            source.sendFailure(Component.literal("A camera file is a file name in " + camerasFolder));
            return 0;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(cameras);
        } catch (IOException e) {
            source.sendFailure(Component.literal("Could not read " + cameras + ": " + e));
            return 0;
        }
        String stem = cameras.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        Path folder = picturesFolder(source).resolve(stem + "-" + LocalDateTime.now().format(FILE_NAME));
        List<CameraLine> parsed = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) continue;
            Optional<CameraLine> camera = CameraLine.parse(lines.get(i), i + 1);
            if (camera.isEmpty()) {
                source.sendFailure(Component.literal(
                    cameras.getFileName() + " line " + (i + 1) + " is not \"x y z yaw pitch\" or \"x y z yaw pitch width height\""
                ));
                return 0;
            }
            parsed.add(camera.get());
        }
        ServerLevel level = source.getLevel();
        writeBatch(folder.toString(), parsed.stream().map(camera -> camera.queue(queue, level, folder)).toList());
        source.sendSuccess(() -> Component.literal(parsed.size() + " pictures queued into " + folder), false);
        return parsed.size();
    }

    private static void writeBatch(String name, List<CompletableFuture<Path>> pictures) {
        long queued = System.nanoTime();
        AtomicInteger failed = new AtomicInteger();
        pictures.forEach(picture -> picture.whenComplete((file, failure) -> {
            if (failure == null) return;
            failed.incrementAndGet();
            LOGGER.error("Level picture in {} failed", name, failure);
        }));
        CompletableFuture.allOf(pictures.stream().map(picture -> picture.exceptionally(failure -> null)).toArray(CompletableFuture[]::new))
            .thenRun(() -> LOGGER.info(
                "Level pictures {} done: {} written, {} failed, {} ms after queueing",
                name, pictures.size() - failed.get(), failed.get(), (System.nanoTime() - queued) / 1_000_000
            ));
    }

    private static Path write(NativeImage image, Path file) {
        try {
            Files.createDirectories(file.getParent());
            Path unfinished = file.resolveSibling(file.getFileName() + ".part");
            image.writeToFile(unfinished);
            Files.move(unfinished, file, StandardCopyOption.ATOMIC_MOVE);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path picturesFolder(CommandSourceStack source) {
        return source.getServer().getServerDirectory().resolve("level-pictures").toAbsolutePath();
    }

    private record CameraLine(int line, Vec3 position, float yaw, float pitch, int width, int height) {
        static Optional<CameraLine> parse(String text, int line) {
            String[] fields = text.trim().split("\\s+");
            if (fields.length != 5 && fields.length != 7) return Optional.empty();
            try {
                Vec3 position = new Vec3(Double.parseDouble(fields[0]), Double.parseDouble(fields[1]), Double.parseDouble(fields[2]));
                float yaw = Float.parseFloat(fields[3]);
                float pitch = Float.parseFloat(fields[4]);
                int width = fields.length == 7 ? Integer.parseInt(fields[5]) : DEFAULT_WIDTH;
                int height = fields.length == 7 ? Integer.parseInt(fields[6]) : DEFAULT_HEIGHT;
                boolean valid = position.lengthSqr() < 1.0E15 && Math.abs(pitch) <= 90.0F && Float.isFinite(yaw)
                    && width >= 1 && width <= MAX_SIZE && height >= 1 && height <= MAX_SIZE;
                return valid ? Optional.of(new CameraLine(line, position, yaw, pitch, width, height)) : Optional.empty();
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }

        CompletableFuture<Path> queue(PictureQueue queue, ServerLevel level, Path folder) {
            Path file = folder.resolve("%05d.png".formatted(line));
            return queue.add(level, new Camera(position.x, position.y, position.z, yaw, pitch), width, height, image -> write(image, file));
        }
    }
}
