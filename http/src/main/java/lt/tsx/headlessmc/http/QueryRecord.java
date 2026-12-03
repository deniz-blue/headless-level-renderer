package lt.tsx.headlessmc.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lt.tsx.headlessmc.api.Default;

final class QueryRecord {
    private QueryRecord() {
    }

    static JsonObject schema(Class<?> type) {
        JsonObject properties = new JsonObject();
        JsonArray required = new JsonArray();
        addParameters(type, false, properties, required);
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        if (!required.isEmpty()) schema.add("required", required);
        return schema;
    }

    static JsonObject toJson(Class<?> type, Map<String, String> query) {
        Set<String> used = new HashSet<>();
        JsonObject json = object(type, query, used);
        for (String name : query.keySet()) if (!used.contains(name)) throw new RequestFailure("unknown parameter " + name);
        return json;
    }

    private static void addParameters(Class<?> type, boolean optional, JsonObject properties, JsonArray required) {
        for (RecordComponent component : type.getRecordComponents()) {
            Class<?> value = RecordJson.rawClass(RecordJson.withoutOptional(component.getGenericType()));
            boolean optionalHere = optional || component.getType() == Optional.class;
            if (value.isRecord()) {
                addParameters(value, optionalHere, properties, required);
                continue;
            }
            if (properties.has(component.getName())) throw new IllegalStateException(type.getSimpleName() + " has two query parameters named " + component.getName());
            properties.add(component.getName(), RecordJson.propertySchema(component));
            if (!optionalHere && component.getAnnotation(Default.class) == null) required.add(component.getName());
        }
    }

    private static JsonObject object(Class<?> type, Map<String, String> query, Set<String> used) {
        JsonObject json = new JsonObject();
        for (RecordComponent component : type.getRecordComponents()) {
            Class<?> value = RecordJson.rawClass(RecordJson.withoutOptional(component.getGenericType()));
            String name = component.getName();
            if (value.isRecord()) {
                JsonObject nested = object(value, query, used);
                if (!nested.isEmpty() || component.getType() != Optional.class) json.add(name, nested);
            } else if (query.containsKey(name)) {
                used.add(name);
                json.add(name, parameter(name, value, query.get(name)));
            }
        }
        return json;
    }

    private static JsonElement parameter(String name, Class<?> type, String text) {
        if (type == int.class || type == long.class || type == double.class || type == float.class) {
            try {
                return new JsonPrimitive(new BigDecimal(text));
            } catch (NumberFormatException e) {
                throw new RequestFailure(name + " must be a number");
            }
        }
        if (type == boolean.class) {
            if (!text.equals("true") && !text.equals("false")) throw new RequestFailure(name + " must be true or false");
            return new JsonPrimitive(Boolean.parseBoolean(text));
        }
        return new JsonPrimitive(text);
    }
}
