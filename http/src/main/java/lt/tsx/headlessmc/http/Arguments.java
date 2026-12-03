package lt.tsx.headlessmc.http;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.Optional;

public final class Arguments {
    private final JsonObject values;

    public Arguments(JsonObject values) {
        this.values = values;
    }

    public String string(String name) {
        return optionalString(name).orElseThrow(() -> new RequestFailure(name + " is required"));
    }

    public Optional<String> optionalString(String name) {
        return primitive(name).map(value -> {
            if (!value.isString()) throw new RequestFailure(name + " must be a string");
            return value.getAsString();
        });
    }

    public Optional<Double> optionalNumber(String name) {
        return primitive(name).map(value -> {
            if (!value.isNumber()) throw new RequestFailure(name + " must be a number");
            return value.getAsDouble();
        });
    }

    private Optional<JsonPrimitive> primitive(String name) {
        if (!values.has(name) || values.get(name).isJsonNull()) return Optional.empty();
        if (!values.get(name).isJsonPrimitive()) throw new RequestFailure(name + " must be a string, number or boolean");
        return Optional.of(values.getAsJsonPrimitive(name));
    }
}
