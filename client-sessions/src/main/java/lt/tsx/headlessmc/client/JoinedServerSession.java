package lt.tsx.headlessmc.client;

import java.util.Map;
import java.util.Optional;
import lt.tsx.headlessmc.session.HandledSession;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.world.entity.player.Player;

public final class JoinedServerSession extends HandledSession {
    private final Connection connection;

    JoinedServerSession(String name, Connection connection, HandlerRegistry handlers) {
        super(name, handlers, Minecraft.getInstance(), Minecraft.getInstance()::isSameThread, Map.of(
            Connection.class, () -> connection,
            RegistryAccess.class, () -> Optional.ofNullable(Minecraft.getInstance().getConnection()).map(ClientPacketListener::registryAccess).orElse(null),
            ClientLevel.class, () -> Minecraft.getInstance().level,
            LocalPlayer.class, () -> Minecraft.getInstance().player,
            Player.class, () -> Minecraft.getInstance().player,
            Minecraft.class, Minecraft::getInstance
        ));
        this.connection = connection;
    }

    Connection connection() {
        return connection;
    }
}
