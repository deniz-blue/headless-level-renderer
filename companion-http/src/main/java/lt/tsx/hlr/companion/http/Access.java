package lt.tsx.hlr.companion.http;

import java.net.URI;
import java.util.Optional;

interface Access {
    Access OPEN = request -> Optional.empty();

    Optional<Response> refusal(IncomingRequest request);

    static Access localhostWithToken(BearerToken token) {
        return request -> {
            String origin = request.header("Origin");
            if (origin != null && !isLoopbackOrigin(origin)) return Optional.of(Response.error(403, "origin not allowed: " + origin));
            if (!token.matchesAuthorizationHeader(request.header("Authorization"))) return Optional.of(Response.error(401, "missing or wrong bearer token"));
            return Optional.empty();
        };
    }

    private static boolean isLoopbackOrigin(String origin) {
        try {
            String host = URI.create(origin).getHost();
            return "localhost".equals(host) || "127.0.0.1".equals(host) || "[::1]".equals(host);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
