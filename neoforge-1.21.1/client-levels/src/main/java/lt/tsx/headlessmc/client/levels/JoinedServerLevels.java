package lt.tsx.headlessmc.client.levels;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.LevelView;
import lt.tsx.headlessmc.api.ViewableLevel;
import lt.tsx.headlessmc.api.ViewableLevels;
import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JoinedServerLevels implements ViewableLevels {
    private static final Logger LOGGER = LoggerFactory.getLogger(JoinedServerLevels.class);

    private volatile JoinedServer joined;

    private final class JoinedServer implements ViewableLevel {
        private final String playerName;
        private final Connection connection;

        private JoinedServer(String playerName, Connection connection) {
            this.playerName = playerName;
            this.connection = connection;
        }

        @Override
        public String id() {
            return playerName;
        }

        @Override
        public Executor levelThread() {
            return Minecraft.getInstance();
        }

        @Override
        public LevelView openView() {
            if (joined != this) throw new IllegalStateException("session " + playerName + " is closed");
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null) throw new IllegalStateException(playerName + " is not in a level");
            return LevelViews.open(minecraft.level);
        }

        @Override
        public Optional<CameraPose> playerEyes() {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return Optional.empty();
            Vec3 eyes = player.getEyePosition();
            return Optional.of(new CameraPose(eyes.x, eyes.y, eyes.z, player.getYRot(), player.getXRot()));
        }
    }

    private JoinedServerLevels() {
    }

    public static JoinedServerLevels followJoinedServer() {
        JoinedServerLevels levels = new JoinedServerLevels();
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class,
            event -> levels.loggedIn(event.getPlayer().getGameProfile().getName(), event.getConnection()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> levels.loggedOut());
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, event -> {
            if (event.getNewScreen() instanceof DisconnectedScreen screen) LOGGER.warn("HeadlessMC disconnected: {}", screen.getNarrationMessage().getString());
        });
        return levels;
    }

    @Override
    public List<String> ids() {
        JoinedServer server = joined;
        return server == null ? List.of() : List.of(server.playerName);
    }

    @Override
    public Optional<ViewableLevel> find(String id) {
        JoinedServer server = joined;
        return server != null && server.playerName.equals(id) ? Optional.of(server) : Optional.empty();
    }

    private void loggedIn(String playerName, Connection connection) {
        JoinedServer current = joined;
        if (current != null && current.connection == connection) return;
        joined = new JoinedServer(playerName, connection);
        LOGGER.info("HeadlessMC session {} joined {}", playerName, connection.getLoggableAddress(true));
    }

    private void loggedOut() {
        JoinedServer current = joined;
        joined = null;
        if (current != null) LOGGER.info("HeadlessMC session {} left", current.playerName);
    }
}
