package lt.tsx.headlessmc.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ToolArguments {
    private final JsonObject values;

    public ToolArguments(JsonObject values) {
        this.values = values;
    }

    public JsonObject asJson() {
        return values.deepCopy();
    }

    public String string(String name) {
        return optionalString(name).orElseThrow(() -> missing(name));
    }

    public Optional<String> optionalString(String name) {
        return primitive(name).map(value -> {
            if (!value.isString()) throw new ToolFailure(name + " must be a string");
            return value.getAsString();
        });
    }

    public double number(String name) {
        return optionalNumber(name).orElseThrow(() -> missing(name));
    }

    public Optional<Double> optionalNumber(String name) {
        return primitive(name).map(value -> {
            if (!value.isNumber()) throw new ToolFailure(name + " must be a number");
            return value.getAsDouble();
        });
    }

    public int integer(String name, int min, int max) {
        return optionalInteger(name, min, max).orElseThrow(() -> missing(name));
    }

    public Optional<Integer> optionalInteger(String name, int min, int max) {
        return optionalNumber(name).map(value -> {
            if (value != Math.rint(value) || value < min || value > max) throw new ToolFailure(name + " must be a whole number from " + min + " to " + max);
            return value.intValue();
        });
    }

    public Optional<Boolean> optionalBoolean(String name) {
        return primitive(name).map(value -> {
            if (!value.isBoolean()) throw new ToolFailure(name + " must be true or false");
            return value.getAsBoolean();
        });
    }

    public List<ToolArguments> objects(String name) {
        List<ToolArguments> objects = new ArrayList<>();
        for (JsonElement element : array(name)) {
            if (!element.isJsonObject()) throw new ToolFailure("every item of " + name + " must be an object");
            objects.add(new ToolArguments(element.getAsJsonObject()));
        }
        return objects;
    }

    public List<String> strings(String name) {
        List<String> strings = new ArrayList<>();
        for (JsonElement element : array(name)) {
            if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) throw new ToolFailure("every item of " + name + " must be a string");
            strings.add(element.getAsString());
        }
        return strings;
    }

    public boolean has(String name) {
        return values.has(name) && !values.get(name).isJsonNull();
    }

    private JsonArray array(String name) {
        if (!has(name)) return new JsonArray();
        if (!values.get(name).isJsonArray()) throw new ToolFailure(name + " must be an array");
        return values.getAsJsonArray(name);
    }

    private Optional<JsonPrimitive> primitive(String name) {
        if (!has(name)) return Optional.empty();
        if (!values.get(name).isJsonPrimitive()) throw new ToolFailure(name + " must be a string, number or boolean");
        return Optional.of(values.getAsJsonPrimitive(name));
    }

    private static ToolFailure missing(String name) {
        return new ToolFailure(name + " is required");
    }
}
