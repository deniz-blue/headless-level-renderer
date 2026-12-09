package lt.tsx.hlr.companion.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

record IncomingRequest(String method, String path, String rawQuery, Map<String, String> headers) {
    private static final int MAX_HEAD_BYTES = 16 * 1024;
    private static final byte[] END_OF_HEAD = {'\r', '\n', '\r', '\n'};

    static IncomingRequest read(InputStream input) throws IOException {
        String[] lines = readHead(input).split("\r\n");
        String[] requestLine = lines[0].split(" ", -1);
        if (requestLine.length != 3 || !requestLine[2].startsWith("HTTP/1.")) throw new RequestFailure("not an HTTP/1.1 request line");
        URI target = target(requestLine[1]);
        Map<String, String> headers = new HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) throw new RequestFailure("malformed header line");
            headers.put(lines[i].substring(0, colon).strip().toLowerCase(Locale.ROOT), lines[i].substring(colon + 1).strip());
        }
        if (headers.containsKey("transfer-encoding") || !headers.getOrDefault("content-length", "0").equals("0")) {
            throw new RequestFailure("requests carry no body");
        }
        return new IncomingRequest(requestLine[0], target.getPath(), target.getRawQuery(), headers);
    }

    String header(String name) {
        return headers.get(name.toLowerCase(Locale.ROOT));
    }

    private static URI target(String text) {
        if (!text.startsWith("/")) throw new RequestFailure("the request target must be a path");
        try {
            return new URI(text);
        } catch (java.net.URISyntaxException e) {
            throw new RequestFailure("malformed request target");
        }
    }

    private static String readHead(InputStream input) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < END_OF_HEAD.length) {
            int next = input.read();
            if (next < 0) throw new IOException("connection closed before the end of the request head");
            if (head.size() >= MAX_HEAD_BYTES) throw new RequestFailure(431, "request head over " + MAX_HEAD_BYTES + " bytes");
            head.write(next);
            matched = next == END_OF_HEAD[matched] ? matched + 1 : next == END_OF_HEAD[0] ? 1 : 0;
        }
        String text = head.toString(StandardCharsets.ISO_8859_1);
        return text.substring(0, text.length() - END_OF_HEAD.length);
    }
}
