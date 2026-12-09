package lt.tsx.hlr.companion.http;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class HttpListener implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(HttpListener.class);
    private static final int MAX_CONNECTIONS = 32;
    private static final int REQUEST_HEAD_SECONDS = 10;
    private static final int DISCARD_SECONDS = 2;

    private final ServerSocketChannel server;
    private final Access access;
    private final CompanionRoutes routes;
    private final ExecutorService connections = Executors.newVirtualThreadPerTaskExecutor();
    private final ScheduledExecutorService timeouts = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("Companion request timeouts").daemon().factory());
    private final Semaphore openConnections = new Semaphore(MAX_CONNECTIONS);
    private final Thread acceptor;

    HttpListener(ServerSocketChannel server, Access access, CompanionRoutes routes, String name) {
        this.server = server;
        this.access = access;
        this.routes = routes;
        this.acceptor = Thread.ofPlatform().name("Companion " + name).daemon().unstarted(this::acceptConnections);
    }

    void start() {
        acceptor.start();
    }

    @Override
    public void close() {
        try {
            server.close();
        } catch (IOException e) {
            LOGGER.warn("Could not close the listening socket: {}", e.toString());
        }
        connections.shutdownNow();
        timeouts.shutdownNow();
    }

    private void acceptConnections() {
        while (server.isOpen()) {
            try {
                SocketChannel connection = server.accept();
                if (!openConnections.tryAcquire()) {
                    refuseBusy(connection);
                    continue;
                }
                connections.execute(() -> serve(connection));
            } catch (ClosedChannelException e) {
                return;
            } catch (IOException e) {
                LOGGER.warn("Could not accept a connection: {}", e.toString());
            }
        }
    }

    private void refuseBusy(SocketChannel connection) {
        try (connection) {
            Response.error(503, "too many open connections").write(Channels.newOutputStream(connection));
        } catch (IOException e) {
            LOGGER.debug("Could not refuse a connection: {}", e.toString());
        }
    }

    private void serve(SocketChannel connection) {
        try (connection) {
            Response response = answer(connection);
            response.write(Channels.newOutputStream(connection));
            discardUnreadRequest(connection);
        } catch (IOException e) {
            LOGGER.debug("Could not answer a request: {}", e.toString());
        } catch (RuntimeException e) {
            LOGGER.error("Request failed", e);
        } finally {
            openConnections.release();
        }
    }

    private void discardUnreadRequest(SocketChannel connection) throws IOException {
        connection.shutdownOutput();
        ScheduledFuture<?> deadline = timeouts.schedule(() -> closeQuietly(connection), DISCARD_SECONDS, TimeUnit.SECONDS);
        try {
            ByteBuffer unread = ByteBuffer.allocate(4096);
            while (connection.read(unread) >= 0) unread.clear();
        } catch (IOException e) {
            LOGGER.debug("Stopped reading the rest of a request: {}", e.toString());
        } finally {
            deadline.cancel(false);
        }
    }

    private Response answer(SocketChannel connection) throws IOException {
        ScheduledFuture<?> deadline = timeouts.schedule(() -> closeQuietly(connection), REQUEST_HEAD_SECONDS, TimeUnit.SECONDS);
        IncomingRequest request;
        try {
            InputStream input = Channels.newInputStream(connection);
            request = IncomingRequest.read(input);
        } catch (RequestFailure e) {
            return Response.error(e.status(), e.getMessage());
        } finally {
            deadline.cancel(false);
        }
        Optional<Response> refusal = access.refusal(request);
        if (refusal.isPresent()) return refusal.get();
        try {
            return routes.answer(request).join();
        } catch (CompletionException e) {
            LOGGER.error("Route {} failed", request.path(), e);
            return Response.error(500, "internal error, see the game log");
        }
    }

    private static void closeQuietly(SocketChannel connection) {
        try {
            connection.close();
        } catch (IOException e) {
            LOGGER.debug("Could not close a connection: {}", e.toString());
        }
    }
}
