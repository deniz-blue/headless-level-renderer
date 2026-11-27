package lt.tsx.headlessmc.packets;

import com.google.common.collect.Multimap;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import sun.misc.Unsafe;

public final class ValueJson {
    private static final int MAX_DEPTH = 16;
    private static final List<CodecEntry<?>> CODECS = List.of(
        new CodecEntry<>(Component.class, () -> ComponentSerialization.CODEC),
        new CodecEntry<>(ItemStack.class, () -> ItemStack.OPTIONAL_CODEC),
        new CodecEntry<>(BlockState.class, () -> BlockState.CODEC),
        new CodecEntry<>(ParticleOptions.class, () -> ParticleTypes.CODEC),
        new CodecEntry<>(DataComponentPatch.class, () -> DataComponentPatch.CODEC)
    );
    private static final Map<Class<?>, Optional<ResourceKey<? extends Registry<?>>>> REGISTRY_BY_ELEMENT_CLASS = new ConcurrentHashMap<>();
    private static final Unsafe UNSAFE = unsafe();

    private record CodecEntry<T>(Class<T> type, Supplier<Codec<T>> codec) {
    }

    private final RegistryAccess registries;
    private final RegistryOps<JsonElement> ops;

    public ValueJson(RegistryAccess registries) {
        this.registries = registries;
        this.ops = registries.createSerializationContext(JsonOps.INSTANCE);
    }

    public JsonElement toJson(Object value, Type declared) {
        return toJson(value, declared, 0);
    }

    public Object fromJson(JsonElement json, Type type) {
        return fromJson(json, type, 0);
    }

    private JsonElement toJson(Object value, Type declared, int depth) {
        if (value == null) return JsonNull.INSTANCE;
        if (depth > MAX_DEPTH) return new JsonPrimitive("too deep");
        try {
            return toJsonChecked(value, declared, depth);
        } catch (RuntimeException | ReflectiveOperationException e) {
            return new JsonPrimitive("unsupported " + value.getClass().getName() + ": " + e.getMessage());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private JsonElement toJsonChecked(Object value, Type declared, int depth) throws ReflectiveOperationException {
        for (CodecEntry<?> entry : CODECS) {
            if (entry.type().isInstance(value)) return (JsonElement) ((Codec) entry.codec().get()).encodeStart(ops, value).getOrThrow();
        }
        if (value instanceof Tag tag) return new JsonPrimitive(tag.toString());
        JsonElement simple = simpleToJson(value);
        if (simple != null) return simple;
        if (value instanceof Holder<?> holder) {
            Optional<? extends ResourceKey<?>> key = holder.unwrapKey();
            return key.isPresent() ? new JsonPrimitive(key.get().location().toString()) : toJson(holder.value(), typeArgument(declared, 0), depth + 1);
        }
        if (value instanceof ResourceKey<?> key) return new JsonPrimitive(key.location().toString());
        if (value instanceof Optional<?> optional) return optional.isPresent() ? toJson(optional.get(), typeArgument(declared, 0), depth + 1) : JsonNull.INSTANCE;
        if (value instanceof Collection<?> collection) {
            JsonArray array = new JsonArray();
            collection.forEach(element -> array.add(toJson(element, typeArgument(declared, 0), depth + 1)));
            return array;
        }
        if (value instanceof Map<?, ?> map) {
            JsonObject object = new JsonObject();
            map.forEach((key, element) -> object.add(keyString(key, typeArgument(declared, 0), depth), toJson(element, typeArgument(declared, 1), depth + 1)));
            return object;
        }
        if (value instanceof Multimap<?, ?> multimap) {
            JsonObject object = new JsonObject();
            multimap.asMap().forEach((key, elements) -> object.add(keyString(key, typeArgument(declared, 0), depth), toJson(elements, Collection.class, depth + 1)));
            return object;
        }
        if (value.getClass().isArray()) {
            JsonArray array = new JsonArray();
            for (int i = 0; i < Array.getLength(value); i++) array.add(toJson(Array.get(value, i), value.getClass().getComponentType(), depth + 1));
            return array;
        }
        Optional<ResourceLocation> registered = registeredId(value);
        if (registered.isPresent()) return new JsonPrimitive(registered.get().toString());
        Class<?> type = value.getClass();
        JsonObject object = new JsonObject();
        if (type.isRecord()) {
            for (RecordComponent component : type.getRecordComponents()) {
                component.getAccessor().setAccessible(true);
                object.add(component.getName(), toJson(component.getAccessor().invoke(value), component.getGenericType(), depth + 1));
            }
            return object;
        }
        if (isGameClass(type)) {
            for (Field field : instanceFields(type)) {
                object.add(field.getName(), toJson(field.get(value), field.getGenericType(), depth + 1));
            }
            return object;
        }
        throw new UnsupportedOperationException("no JSON form");
    }

    private String keyString(Object key, Type declared, int depth) {
        JsonElement json = toJson(key, declared, depth + 1);
        return json.isJsonPrimitive() ? json.getAsString() : json.toString();
    }

    private static JsonElement simpleToJson(Object value) {
        return switch (value) {
            case String string -> new JsonPrimitive(string);
            case Boolean bool -> new JsonPrimitive(bool);
            case Character character -> new JsonPrimitive(character);
            case Number number -> new JsonPrimitive(number);
            case UUID uuid -> new JsonPrimitive(uuid.toString());
            case ResourceLocation location -> new JsonPrimitive(location.toString());
            case Enum<?> constant -> new JsonPrimitive(constant.name());
            case byte[] bytes -> new JsonPrimitive(Base64.getEncoder().encodeToString(bytes));
            case BitSet bits -> {
                JsonArray array = new JsonArray();
                bits.stream().forEach(array::add);
                yield array;
            }
            case Instant instant -> new JsonPrimitive(instant.toString());
            default -> null;
        };
    }

    private Object fromJson(JsonElement json, Type type, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("value nests deeper than " + MAX_DEPTH);
        Class<?> raw = rawClass(type);
        if (json == null || json.isJsonNull()) {
            if (raw == Optional.class) return Optional.empty();
            if (raw.isPrimitive()) throw new IllegalArgumentException("a " + raw + " cannot be null");
            return null;
        }
        try {
            return fromJsonChecked(json, type, raw, depth);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException | ReflectiveOperationException | CommandSyntaxException e) {
            throw new IllegalArgumentException("cannot read " + json + " as " + type.getTypeName() + ": " + e.getMessage(), e);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object fromJsonChecked(JsonElement json, Type type, Class<?> raw, int depth) throws ReflectiveOperationException, CommandSyntaxException {
        for (CodecEntry<?> entry : CODECS) {
            if (raw.isAssignableFrom(entry.type()) && raw != Object.class) return entry.codec().get().parse(ops, json).getOrThrow();
        }
        if (Tag.class.isAssignableFrom(raw)) return new TagParser(new StringReader(json.getAsString())).readValue();
        Object simple = simpleFromJson(json, raw);
        if (simple != null) return simple;
        if (raw == Holder.class) {
            Class<?> element = rawClass(typeArgument(type, 0));
            return registry(element).getHolderOrThrow(ResourceKey.create(registryKey(element), ResourceLocation.parse(json.getAsString())));
        }
        if (raw == ResourceKey.class) return ResourceKey.create(registryKey(rawClass(typeArgument(type, 0))), ResourceLocation.parse(json.getAsString()));
        if (raw == Optional.class) return Optional.ofNullable(fromJson(json, typeArgument(type, 0), depth + 1));
        if (Collection.class.isAssignableFrom(raw)) return collectionFromJson(json.getAsJsonArray(), type, raw, depth);
        if (Map.class.isAssignableFrom(raw)) return mapFromJson(json.getAsJsonObject(), type, raw, depth);
        if (raw.isArray()) {
            JsonArray array = json.getAsJsonArray();
            Object result = Array.newInstance(raw.getComponentType(), array.size());
            for (int i = 0; i < array.size(); i++) Array.set(result, i, fromJson(array.get(i), raw.getComponentType(), depth + 1));
            return result;
        }
        if (json.isJsonPrimitive() && registryKeyFor(raw).isPresent()) {
            Registry<?> registry = registry(raw);
            ResourceLocation id = ResourceLocation.parse(json.getAsString());
            return registry.getOptional(id).orElseThrow(() -> new IllegalArgumentException("no " + id + " in " + registry.key().location()));
        }
        if (raw.isRecord()) {
            JsonObject object = json.getAsJsonObject();
            RecordComponent[] components = raw.getRecordComponents();
            requireFields(raw, object, List.of(components).stream().map(component -> component.getName() + ": " + component.getGenericType().getTypeName()).toList(),
                List.of(components).stream().map(RecordComponent::getName).toList());
            Object[] arguments = new Object[components.length];
            Class<?>[] parameterTypes = new Class<?>[components.length];
            for (int i = 0; i < components.length; i++) {
                arguments[i] = fromJson(object.get(components[i].getName()), components[i].getGenericType(), depth + 1);
                parameterTypes[i] = components[i].getType();
            }
            Constructor<?> constructor = raw.getDeclaredConstructor(parameterTypes);
            constructor.setAccessible(true);
            return constructor.newInstance(arguments);
        }
        if (isGameClass(raw) && !raw.isInterface() && !Modifier.isAbstract(raw.getModifiers())) {
            JsonObject object = json.getAsJsonObject();
            List<Field> fields = instanceFields(raw);
            requireFields(raw, object, fields.stream().map(field -> field.getName() + ": " + field.getGenericType().getTypeName()).toList(),
                fields.stream().map(Field::getName).toList());
            Object instance = UNSAFE.allocateInstance(raw);
            for (Field field : fields) field.set(instance, fromJson(object.get(field.getName()), field.getGenericType(), depth + 1));
            return instance;
        }
        throw new IllegalArgumentException("cannot build a " + type.getTypeName() + " from JSON");
    }

    private static void requireFields(Class<?> type, JsonObject object, List<String> described, List<String> names) {
        boolean missing = names.stream().anyMatch(name -> !object.has(name));
        boolean extra = object.keySet().stream().anyMatch(name -> !names.contains(name));
        if (missing || extra) throw new IllegalArgumentException(type.getSimpleName() + " needs exactly the fields " + described + ", got " + object.keySet());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object simpleFromJson(JsonElement json, Class<?> raw) {
        if (raw == String.class) return json.getAsString();
        if (raw == boolean.class || raw == Boolean.class) return json.getAsBoolean();
        if (raw == int.class || raw == Integer.class) return json.getAsInt();
        if (raw == long.class || raw == Long.class) return json.getAsLong();
        if (raw == double.class || raw == Double.class) return json.getAsDouble();
        if (raw == float.class || raw == Float.class) return json.getAsFloat();
        if (raw == short.class || raw == Short.class) return json.getAsShort();
        if (raw == byte.class || raw == Byte.class) return json.getAsByte();
        if (raw == char.class || raw == Character.class) return json.getAsString().charAt(0);
        if (raw == UUID.class) return UUID.fromString(json.getAsString());
        if (raw == ResourceLocation.class) return ResourceLocation.parse(json.getAsString());
        if (raw.isEnum()) return Enum.valueOf((Class) raw, json.getAsString());
        if (raw == byte[].class) return Base64.getDecoder().decode(json.getAsString());
        if (raw == BitSet.class) {
            BitSet bits = new BitSet();
            json.getAsJsonArray().forEach(index -> bits.set(index.getAsInt()));
            return bits;
        }
        if (raw == Instant.class) return json.getAsJsonPrimitive().isNumber() ? Instant.ofEpochMilli(json.getAsLong()) : Instant.parse(json.getAsString());
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object collectionFromJson(JsonArray array, Type type, Class<?> raw, int depth) {
        Type elementType = typeArgument(type, 0);
        Collection<Object> result;
        if (raw == EnumSet.class) result = EnumSet.noneOf((Class) rawClass(elementType));
        else if (raw == NonNullList.class) result = NonNullList.create();
        else if (raw.isAssignableFrom(ArrayList.class)) result = new ArrayList<>();
        else if (raw.isAssignableFrom(LinkedHashSet.class)) result = new LinkedHashSet<>();
        else throw new IllegalArgumentException("cannot build a " + raw.getName());
        array.forEach(element -> result.add(fromJson(element, elementType, depth + 1)));
        return result;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object mapFromJson(JsonObject object, Type type, Class<?> raw, int depth) {
        Type keyType = typeArgument(type, 0);
        Map<Object, Object> result;
        if (raw == EnumMap.class) result = new EnumMap(rawClass(keyType));
        else if (raw.isAssignableFrom(LinkedHashMap.class)) result = new LinkedHashMap<>();
        else throw new IllegalArgumentException("cannot build a " + raw.getName());
        object.entrySet().forEach(entry -> result.put(fromJson(new JsonPrimitive(entry.getKey()), keyType, depth + 1), fromJson(entry.getValue(), typeArgument(type, 1), depth + 1)));
        return result;
    }

    private Optional<ResourceLocation> registeredId(Object value) {
        Optional<ResourceKey<? extends Registry<?>>> key = REGISTRY_BY_ELEMENT_CLASS.computeIfAbsent(value.getClass(), ignored -> findRegistryContaining(value));
        return key.flatMap(registries::registry).flatMap(registry -> registry.getResourceKey(cast(value))).map(ResourceKey::location);
    }

    private Optional<ResourceKey<? extends Registry<?>>> findRegistryContaining(Object value) {
        return registries.registries()
            .filter(entry -> entry.value().getResourceKey(cast(value)).isPresent())
            .<ResourceKey<? extends Registry<?>>>map(RegistryAccess.RegistryEntry::key)
            .findFirst();
    }

    private Optional<ResourceKey<? extends Registry<?>>> registryKeyFor(Class<?> elementClass) {
        if (elementClass == Object.class || elementClass.isPrimitive()) return Optional.empty();
        if (Level.class.isAssignableFrom(elementClass)) return Optional.of(Registries.DIMENSION);
        return registries.registries()
            .filter(entry -> entry.value().stream().findFirst().filter(elementClass::isInstance).isPresent())
            .<ResourceKey<? extends Registry<?>>>map(RegistryAccess.RegistryEntry::key)
            .findFirst();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private ResourceKey registryKey(Class<?> elementClass) {
        return registryKeyFor(elementClass).orElseThrow(() -> new IllegalArgumentException("no registry holds " + elementClass.getName()));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Registry registry(Class<?> elementClass) {
        return registries.registryOrThrow(registryKey(elementClass));
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object value) {
        return (T) value;
    }

    private static boolean isGameClass(Class<?> type) {
        String name = type.getName();
        return name.startsWith("net.minecraft.") || name.startsWith("com.mojang.");
    }

    private static List<Field> instanceFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            List<Field> declared = new ArrayList<>();
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
                field.setAccessible(true);
                declared.add(field);
            }
            fields.addAll(0, declared);
        }
        return fields;
    }

    static Class<?> rawClass(Type type) {
        return switch (type) {
            case Class<?> plain -> plain;
            case ParameterizedType parameterized -> rawClass(parameterized.getRawType());
            case WildcardType wildcard -> rawClass(wildcard.getUpperBounds()[0]);
            case TypeVariable<?> variable -> rawClass(variable.getBounds()[0]);
            case GenericArrayType array -> Array.newInstance(rawClass(array.getGenericComponentType()), 0).getClass();
            default -> Object.class;
        };
    }

    static Type typeArgument(Type type, int index) {
        if (type instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments().length > index) {
            return parameterized.getActualTypeArguments()[index];
        }
        return Object.class;
    }

    private static Unsafe unsafe() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (Unsafe) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
