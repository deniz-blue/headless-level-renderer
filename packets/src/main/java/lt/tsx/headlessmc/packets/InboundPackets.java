package lt.tsx.headlessmc.packets;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import java.util.UUID;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.Subscription;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;

public final class InboundPackets {
    private InboundPackets() {
    }

    public static Subscription listen(Connection connection, Consumer<Packet<?>> listener) {
        String handlerName = "headlessmc_inbound_" + UUID.randomUUID();
        ChannelPipeline pipeline = connection.channel().pipeline();
        pipeline.addBefore("packet_handler", handlerName, new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object message) {
                if (message instanceof Packet<?> packet) deliver(packet, listener);
                context.fireChannelRead(message);
            }
        });
        return () -> {
            if (pipeline.get(handlerName) != null) pipeline.remove(handlerName);
        };
    }

    private static void deliver(Packet<?> packet, Consumer<Packet<?>> listener) {
        if (packet instanceof BundlePacket<?> bundle) {
            bundle.subPackets().forEach(inner -> deliver(inner, listener));
            return;
        }
        listener.accept(packet);
    }
}
