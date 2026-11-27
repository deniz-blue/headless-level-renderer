package blue.deniz.headlessrenderer.server;

import blue.deniz.botplayers.BotPlayer;
import blue.deniz.botplayers.BotPlayers;
import blue.deniz.botplayers.MovementInput;
import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

final class BotWalks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double COAST_TICKS_OF_VELOCITY = 2.2;
    private static final double GAIN = 3.0;
    private static final double STOPPED_DISTANCE = 0.02;
    private static final double STOPPED_SPEED = 0.003;

    private record Walk(BotPlayer bot, double targetX, double targetZ, double axisX, double axisZ) {
    }

    private final Map<String, Walk> active = new ConcurrentHashMap<>();

    void start(BotPlayer bot, double targetX, double targetZ) {
        ServerPlayer player = bot.player();
        double deltaX = targetX - player.getX();
        double deltaZ = targetZ - player.getZ();
        double length = Math.hypot(deltaX, deltaZ);
        float yaw = Mth.wrapDegrees((float) (-Mth.atan2(deltaX, deltaZ) * Mth.RAD_TO_DEG));
        bot.setMovement(bot.movement().withLook(yaw, 0.0F));
        active.put(bot.name(), new Walk(bot, targetX, targetZ, deltaX / length, deltaZ / length));
    }

    void tick() {
        active.values().removeIf(walk -> BotPlayers.find(walk.bot().name()).filter(walk.bot()::equals).isEmpty());
        active.values().forEach(this::step);
    }

    private void step(Walk walk) {
        ServerPlayer player = walk.bot().player();
        double remaining = (walk.targetX() - player.getX()) * walk.axisX() + (walk.targetZ() - player.getZ()) * walk.axisZ();
        Vec3 velocity = player.getDeltaMovement();
        double along = velocity.x * walk.axisX() + velocity.z * walk.axisZ();
        if (Math.abs(remaining) < STOPPED_DISTANCE && Math.abs(along) < STOPPED_SPEED) {
            finish(walk, player, remaining);
            return;
        }
        float forward = (float) Mth.clamp((remaining - along * COAST_TICKS_OF_VELOCITY) * GAIN, -1.0, 1.0);
        MovementInput current = walk.bot().movement();
        walk.bot().setMovement(new MovementInput(forward, 0.0F, false, false, false, current.yaw(), current.pitch()));
    }

    private void finish(Walk walk, ServerPlayer player, double remaining) {
        MovementInput current = walk.bot().movement();
        walk.bot().setMovement(MovementInput.STANDING.withLook(current.yaw(), current.pitch()));
        active.remove(walk.bot().name());
        LOGGER.info("walk finished: {} at {} {} {} remaining {}", walk.bot().name(), player.getX(), player.getY(), player.getZ(), remaining);
    }
}
