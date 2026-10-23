package com.digicube.dev;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonWriter;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;

/**
 * Canonical JSON of loaded game objects, for the dumps that compare two builds of DigiCube line by line.
 *
 * <p>Records give their components and DigiCube's own classes their fields; a registered object (an item, an effect,
 * a sound) gives its registry id, a holder its key; lists keep their order, while sets and maps are sorted, and a long
 * list gives its length and hash; anything else gives its {@code toString()}, or its class when that text is an
 * identity hash. {@link #write} sorts every
 * object's keys, so the same objects give the same text on every loader and every run.
 */
public final class DumpJson {

    private static final int MAX_DEPTH = 64;
    /** A list of numbers whose compact text is longer than this is written as its digest. */
    private static final int MAX_NUMBERS_TEXT = 2048;
    /** Any other list whose compact text is longer than this is written as its digest. */
    private static final int MAX_LIST_TEXT = 16384;

    private final Map<Object, Boolean> path = new IdentityHashMap<>();
    private final Map<Class<?>, Optional<Registry<Object>>> registries = new HashMap<>();

    /** The value as JSON. */
    public JsonElement of(Object value) {
        return of(value, 0);
    }

    /** The JSON as text: two-space indents, every object's keys sorted. */
    public static String write(JsonElement json) {
        StringWriter text = new StringWriter();
        try (JsonWriter writer = new JsonWriter(text)) {
            writer.setIndent("  ");
            writer.setHtmlSafe(false);
            writer.setSerializeNulls(true);
            write(writer, sorted(json));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return text + "\n";
    }

    private static void write(JsonWriter writer, JsonElement json) throws IOException {
        if (json.isJsonNull()) {
            writer.nullValue();
        } else if (json.isJsonArray()) {
            writer.beginArray();
            for (JsonElement element : json.getAsJsonArray()) write(writer, element);
            writer.endArray();
        } else if (json.isJsonObject()) {
            writer.beginObject();
            for (var entry : json.getAsJsonObject().entrySet()) {
                writer.name(entry.getKey());
                write(writer, entry.getValue());
            }
            writer.endObject();
        } else {
            JsonPrimitive primitive = json.getAsJsonPrimitive();
            if (primitive.isBoolean()) writer.value(primitive.getAsBoolean());
            else if (primitive.isNumber()) writer.value(primitive.getAsNumber());
            else writer.value(primitive.getAsString());
        }
    }

    private JsonElement of(Object value, int depth) {
        switch (value) {
            case null -> { return JsonNull.INSTANCE; }
            case JsonElement json -> { return json; }
            case Boolean bool -> { return new JsonPrimitive(bool); }
            case Double number when !Double.isFinite(number) -> { return new JsonPrimitive(number.toString()); }
            case Float number when !Float.isFinite(number) -> { return new JsonPrimitive(number.toString()); }
            case Number number -> { return new JsonPrimitive(number); }
            case CharSequence text -> { return new JsonPrimitive(text.toString()); }
            case Character character -> { return new JsonPrimitive(character.toString()); }
            case Enum<?> constant -> { return new JsonPrimitive(constant.name()); }
            case Identifier id -> { return new JsonPrimitive(id.toString()); }
            case ResourceKey<?> key -> { return new JsonPrimitive(key.toString()); }
            case TagKey<?> tag -> { return new JsonPrimitive(tag.toString()); }
            case Class<?> type -> { return new JsonPrimitive(type.getName()); }
            case Component component -> { return new JsonPrimitive(component.getString()); }
            case Optional<?> optional -> { return of(optional.orElse(null), depth); }
            case OptionalInt optional -> { return optional.isPresent() ? new JsonPrimitive(optional.getAsInt()) : JsonNull.INSTANCE; }
            case OptionalLong optional -> { return optional.isPresent() ? new JsonPrimitive(optional.getAsLong()) : JsonNull.INSTANCE; }
            case OptionalDouble optional -> { return optional.isPresent() ? of(optional.getAsDouble(), depth) : JsonNull.INSTANCE; }
            case Holder<?> holder -> {
                var key = holder.unwrapKey();
                return key.isPresent() ? new JsonPrimitive(key.get().toString()) : of(holder.value(), depth);
            }
            case SoundEvent sound -> {
                Identifier id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
                return new JsonPrimitive((id == null ? sound.location() : id).toString());
            }
            default -> {
                if (depth > MAX_DEPTH) return new JsonPrimitive("<deeper than " + MAX_DEPTH + ">");
                if (path.put(value, Boolean.TRUE) != null) return new JsonPrimitive("<cycle " + value.getClass().getName() + ">");
                try {
                    return structure(value, depth + 1);
                } finally {
                    path.remove(value);
                }
            }
        }
    }

    private JsonElement structure(Object value, int depth) {
        Class<?> type = value.getClass();
        if (type.isArray()) {
            JsonArray array = new JsonArray();
            for (int i = 0, n = Array.getLength(value); i < n; i++) array.add(of(Array.get(value, i), depth));
            return digested(array);
        }
        if (value instanceof Map<?, ?> map) {
            JsonObject object = new JsonObject();
            Map<String, JsonElement> entries = new TreeMap<>();
            for (var entry : map.entrySet()) entries.put(key(entry.getKey(), depth), of(entry.getValue(), depth));
            entries.forEach(object::add);
            return object;
        }
        if (value instanceof Set<?> set) {
            List<JsonElement> elements = new ArrayList<>();
            for (Object element : set) elements.add(of(element, depth));
            elements.sort(Comparator.comparing(JsonElement::toString));
            JsonArray array = new JsonArray();
            elements.forEach(array::add);
            return array;
        }
        if (value instanceof Iterable<?> iterable) {
            JsonArray array = new JsonArray();
            for (Object element : iterable) array.add(of(element, depth));
            return digested(array);
        }
        if (type.isRecord()) return record(value, type, depth);
        Identifier registered = registeredId(value);
        if (registered != null) return new JsonPrimitive(registered.toString());
        if (type.isSynthetic() || type.isHidden() || type.getName().contains("$$Lambda")) return new JsonPrimitive("<function>");
        if (type.getName().startsWith("com.digicube.")) return fields(value, type, depth);
        String text = value.toString();
        boolean identity = text.endsWith("@" + Integer.toHexString(System.identityHashCode(value)));
        return new JsonPrimitive(identity ? type.getName() : text);
    }

    private JsonObject record(Object value, Class<?> type, int depth) {
        JsonObject object = new JsonObject();
        for (RecordComponent component : type.getRecordComponents()) {
            try {
                var accessor = component.getAccessor();
                accessor.setAccessible(true);
                object.add(component.getName(), of(accessor.invoke(value), depth));
            } catch (IllegalAccessException | InvocationTargetException e) {
                throw new IllegalStateException("cannot read " + type.getName() + "." + component.getName(), e);
            }
        }
        return object;
    }

    private JsonObject fields(Object value, Class<?> type, int depth) {
        JsonObject object = new JsonObject();
        object.addProperty("class", type.getName());
        for (Class<?> c = type; c != null && c.getName().startsWith("com.digicube."); c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers) || field.isSynthetic()) continue;
                try {
                    field.setAccessible(true);
                    String name = c == type ? field.getName() : c.getSimpleName() + "." + field.getName();
                    object.add(name, of(field.get(value), depth));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("cannot read " + c.getName() + "." + field.getName(), e);
                }
            }
        }
        return object;
    }

    /**
     * A long list (a clip's frames, a volume's samples, baked from data) as its count and the SHA-256 of its compact
     * text: any change still shows, and the dump stays small enough to read.
     */
    private static JsonElement digested(JsonArray array) {
        String text = array.toString();
        if (text.length() <= (numeric(array) ? MAX_NUMBERS_TEXT : MAX_LIST_TEXT)) return array;
        JsonObject digest = new JsonObject();
        digest.addProperty("items", array.size());
        digest.addProperty("sha256", sha256(text));
        return digest;
    }

    private static boolean numeric(JsonElement json) {
        if (json.isJsonPrimitive()) return json.getAsJsonPrimitive().isNumber();
        if (json.isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray()) if (!numeric(element)) return false;
            return true;
        }
        if (json.isJsonObject()) return json.getAsJsonObject().has("sha256") && json.getAsJsonObject().size() == 2;
        return false;
    }

    /** The SHA-256 of the text, in hex. */
    public static String sha256(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    /** The SHA-256 of the bytes, in hex. */
    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }

    private String key(Object key, int depth) {
        JsonElement json = of(key, depth);
        return json.isJsonPrimitive() ? json.getAsString() : json.toString();
    }

    /**
     * The id of a value held by a built-in registry, its registry found once per class and remembered. Asks
     * {@code getResourceKey}: a defaulted registry's {@code getKey} answers its default id for a stranger.
     */
    @SuppressWarnings("unchecked")
    private Identifier registeredId(Object value) {
        var registry = registries.get(value.getClass());
        if (registry == null) {
            registry = Optional.empty();
            for (Registry<?> candidate : BuiltInRegistries.REGISTRY) {
                if (((Registry<Object>) candidate).getResourceKey(value).isPresent()) {
                    registry = Optional.of((Registry<Object>) candidate);
                    break;
                }
            }
            registries.put(value.getClass(), registry);
        }
        return registry.flatMap(r -> r.getResourceKey(value)).map(ResourceKey::identifier).orElse(null);
    }

    private static JsonElement sorted(JsonElement json) {
        if (json.isJsonArray()) {
            JsonArray array = new JsonArray();
            for (JsonElement element : json.getAsJsonArray()) array.add(sorted(element));
            return array;
        }
        if (json.isJsonObject()) {
            Map<String, JsonElement> entries = new TreeMap<>();
            for (var entry : json.getAsJsonObject().entrySet()) entries.put(entry.getKey(), sorted(entry.getValue()));
            JsonObject object = new JsonObject();
            entries.forEach(object::add);
            return object;
        }
        return json;
    }
}
