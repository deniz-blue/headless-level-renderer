package lt.tsx.headlessmc.packets;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;

public final class PacketSending {
    private PacketSending() {
    }

    public static CompletionStage<Void> send(Connection connection, Packet<?> packet) {
        if (!connection.isConnected()) return CompletableFuture.failedFuture(new IllegalStateException("connection is closed"));
        CompletableFuture<Void> written = new CompletableFuture<>();
        connection.send(packet, new PacketSendListener() {
            @Override
            public void onSuccess() {
                written.complete(null);
            }

            @Override
            public Packet<?> onFailure() {
                written.completeExceptionally(new IllegalStateException("could not write " + packet.type().id()));
                return null;
            }
        });
        return written;
    }
}
