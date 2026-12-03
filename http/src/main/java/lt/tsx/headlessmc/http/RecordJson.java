package lt.tsx.headlessmc.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.google.gson.JsonParser;
import lt.tsx.headlessmc.api.Default;
import lt.tsx.headlessmc.api.Description;

public final class RecordJson {
    private RecordJson() {
    }

    public static JsonElement toJson(Object value) {
        return switch (value) {
            case null -> JsonNull.INSTANCE;
            case JsonElement json -> json;
            case String string -> new JsonPrimitive(string);
            case Number number -> new JsonPrimitive(number);
            case Boolean bool -> new JsonPrimitive(bool);
            case Enum<?> constant -> new JsonPrimitive(constant.name());
            case UUID uuid -> new JsonPrimitive(uuid.toString());
            case byte[] bytes -> new JsonPrimitive(Base64.getEncoder().encodeToString(bytes));
            case Optional<?> optional -> toJson(optional.orElse(null));
            case Collection<?> collection -> {
                JsonArray array = new JsonArray();
                collection.forEach(element -> array.add(toJson(element)));
                yield array;
            }
            case Map<?, ?> map -> {
                JsonObject object = new JsonObject();
                map.forEach((key, element) -> object.add(String.valueOf(key), toJson(element)));
                yield object;
            }
            case Record record -> {
                JsonObject object = new JsonObject();
                for (RecordComponent component : record.getClass().getRecordComponents()) {
                    object.add(component.getName(), toJson(read(component, record)));
                }
                yield object;
            }
            default -> new JsonPrimitive(value.toString());
        };
    }

    public static Object fromJson(JsonElement json, Type type) {
        Class<?> raw = rawClass(type);
        if (json == null || json.isJsonNull()) {
            if (raw == Optional.class) return Optional.empty();
            throw new RequestFailure("a " + raw.getSimpleName() + " cannot be null");
        }
        try {
            return fromJsonChecked(json, type, raw);
        } catch (IllegalStateException | UnsupportedOperationException | NumberFormatException | ClassCastException | ArithmeticException e) {
            throw new RequestFailure("cannot read " + json + " as " + raw.getSimpleName());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object fromJsonChecked(JsonElement json, Type type, Class<?> raw) {
        if (raw == String.class) return primitive(json, raw).getAsString();
        if (raw == int.class || raw == Integer.class) return wholeNumber(json, raw).intValueExact();
        if (raw == long.class || raw == Long.class) return wholeNumber(json, raw).longValueExact();
        if (raw == double.class || raw == Double.class) return primitive(json, raw).getAsDouble();
        if (raw == float.class || raw == Float.class) return primitive(json, raw).getAsFloat();
        if (raw == boolean.class || raw == Boolean.class) {
            if (!primitive(json, raw).isBoolean()) throw new RequestFailure(json + " is not true or false");
            return json.getAsBoolean();
        }
        if (raw.isEnum()) {
            try {
                return Enum.valueOf((Class) raw, primitive(json, raw).getAsString());
            } catch (IllegalArgumentException e) {
                throw new RequestFailure(json + " is not one of " + List.of(raw.getEnumConstants()));
            }
        }
        if (raw == UUID.class) return UUID.fromString(primitive(json, raw).getAsString());
        if (raw == byte[].class) {
            try {
                return Base64.getDecoder().decode(primitive(json, raw).getAsString());
            } catch (IllegalArgumentException e) {
                throw new RequestFailure(json + " is not base64");
            }
        }
        if (raw == JsonObject.class) {
            if (!json.isJsonObject()) throw new RequestFailure(json + " is not a JSON object");
            return json.getAsJsonObject();
        }
        if (raw == JsonElement.class) return json;
        if (raw == Optional.class) return Optional.of(fromJson(json, typeArgument(type)));
        if (raw.isRecord()) return recordFromJson(json, raw);
        throw new RequestFailure("arguments cannot hold a " + raw.getSimpleName());
    }

    public static Object recordFromJson(JsonElement json, Class<?> type) {
        if (!json.isJsonObject()) throw new RequestFailure(json + " is not an object for " + type.getSimpleName());
        JsonObject object = json.getAsJsonObject();
        RecordComponent[] components = type.getRecordComponents();
        for (String name : object.keySet()) {
            if (List.of(components).stream().noneMatch(component -> component.getName().equals(name))) {
                throw new RequestFailure(type.getSimpleName() + " has no field " + name);
            }
        }
        Object[] arguments = new Object[components.length];
        Class<?>[] parameterTypes = new Class<?>[components.length];
        for (int i = 0; i < components.length; i++) {
            RecordComponent component = components[i];
            parameterTypes[i] = component.getType();
            JsonElement value = object.get(component.getName());
            Default fallback = component.getAnnotation(Default.class);
            if (value == null && fallback != null) value = JsonParser.parseString(fallback.value());
            if (value == null && component.getType() != Optional.class) throw new RequestFailure(component.getName() + " is required");
            arguments[i] = fromJson(value, component.getGenericType());
        }
        try {
            Constructor<?> constructor = type.getDeclaredConstructor(parameterTypes);
            constructor.setAccessible(true);
            return constructor.newInstance(arguments);
        } catch (InvocationTargetException e) {
            throw new RequestFailure(type.getSimpleName() + ": " + e.getCause().getMessage());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static JsonObject schema(Type type, String description) {
        Class<?> raw = rawClass(type);
        JsonObject schema = new JsonObject();
        if (raw == String.class || raw == UUID.class) schema.addProperty("type", "string");
        else if (raw == byte[].class) {
            schema.addProperty("type", "string");
            schema.addProperty("contentEncoding", "base64");
        } else if (raw == int.class || raw == Integer.class || raw == long.class || raw == Long.class) schema.addProperty("type", "integer");
        else if (raw == double.class || raw == Double.class || raw == float.class || raw == Float.class) schema.addProperty("type", "number");
        else if (raw == boolean.class || raw == Boolean.class) schema.addProperty("type", "boolean");
        else if (raw.isEnum()) {
            schema.addProperty("type", "string");
            JsonArray values = new JsonArray();
            for (Object constant : raw.getEnumConstants()) values.add(((Enum<?>) constant).name());
            schema.add("enum", values);
        } else if (raw == JsonObject.class) schema.addProperty("type", "object");
        else if (raw == Optional.class) return schema(typeArgument(type), description);
        else if (raw.isRecord()) schema = recordSchema(raw);
        if (description == null && raw.getAnnotation(Description.class) != null) description = raw.getAnnotation(Description.class).value();
        if (description != null) schema.addProperty("description", description);
        return schema;
    }

    public static JsonObject recordSchema(Class<?> type) {
        JsonObject properties = new JsonObject();
        JsonArray required = new JsonArray();
        for (RecordComponent component : type.getRecordComponents()) {
            properties.add(component.getName(), propertySchema(component));
            if (component.getType() != Optional.class && component.getAnnotation(Default.class) == null) required.add(component.getName());
        }
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        if (!required.isEmpty()) schema.add("required", required);
        schema.addProperty("additionalProperties", false);
        return schema;
    }

    static JsonObject propertySchema(RecordComponent component) {
        Description description = component.getAnnotation(Description.class);
        JsonObject property = schema(component.getGenericType(), description == null ? null : description.value());
        Default fallback = component.getAnnotation(Default.class);
        if (fallback != null) property.add("default", JsonParser.parseString(fallback.value()));
        return property;
    }

    private static Object read(RecordComponent component, Record record) {
        try {
            component.getAccessor().setAccessible(true);
            return component.getAccessor().invoke(record);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonPrimitive primitive(JsonElement json, Class<?> type) {
        if (!json.isJsonPrimitive()) throw new RequestFailure(json + " is not a " + type.getSimpleName());
        return json.getAsJsonPrimitive();
    }

    private static BigDecimal wholeNumber(JsonElement json, Class<?> type) {
        JsonPrimitive primitive = primitive(json, type);
        if (!primitive.isNumber()) throw new RequestFailure(json + " is not a number");
        BigDecimal value = primitive.getAsBigDecimal();
        if (value.stripTrailingZeros().scale() > 0) throw new RequestFailure(json + " is not a whole number");
        return value;
    }

    static Class<?> rawClass(Type type) {
        if (type instanceof Class<?> plain) return plain;
        if (type instanceof ParameterizedType parameterized) return (Class<?>) parameterized.getRawType();
        return Object.class;
    }

    static Type withoutOptional(Type type) {
        return rawClass(type) == Optional.class ? typeArgument(type) : type;
    }

    private static Type typeArgument(Type type) {
        return type instanceof ParameterizedType parameterized ? parameterized.getActualTypeArguments()[0] : Object.class;
    }
}
