package lt.tsx.headlessmc.http;

import com.google.gson.JsonObject;
import java.util.Map;

public record Request(Map<String, String> query, JsonObject body) {
    public Arguments arguments() {
        return new Arguments(body);
    }
}
