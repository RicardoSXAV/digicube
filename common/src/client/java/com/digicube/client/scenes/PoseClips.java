package com.digicube.client.scenes;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Clip clocks for scene sampling; tracks are skipped, and only the ordinary model evaluates the poses. */
final class PoseClips {
    record Clock(int length, boolean loop) {}
    final Map<String, Clock> clocks = new LinkedHashMap<>();
    final JsonObject model;

    PoseClips(Identifier species) {
        String root = "/assets/" + species.getNamespace() + "/models/entity/";
        model = object(root + "ground_models.json").getAsJsonObject("models").getAsJsonObject(species.getPath());
        String path = root + species.getPath() + ".animation.json";
        try (var input = PoseClips.class.getResourceAsStream(path)) {
            if (input == null) throw new IllegalStateException("missing pose clips " + path);
            try (var reader = new JsonReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                reader.beginObject();
                JsonObject blends = null;
                while (reader.hasNext()) {
                    switch (reader.nextName()) {
                        case "clips" -> {
                            reader.beginObject();
                            while (reader.hasNext()) {
                                String name = reader.nextName();
                                int length = 0;
                                boolean loop = false;
                                reader.beginObject();
                                while (reader.hasNext()) {
                                    switch (reader.nextName()) {
                                        case "length" -> length = (int) Math.ceil(reader.nextDouble());
                                        case "loop" -> loop = reader.nextBoolean();
                                        default -> reader.skipValue();
                                    }
                                }
                                reader.endObject();
                                clocks.put(name, new Clock(length, loop));
                            }
                            reader.endObject();
                        }
                        case "blends" -> blends = JsonParser.parseReader(reader).getAsJsonObject();
                        default -> reader.skipValue();
                    }
                }
                reader.endObject();
                if (blends != null) for (var entry : blends.entrySet()) {
                    var rows = entry.getValue().getAsJsonArray();
                    clocks.putIfAbsent(entry.getKey(), clock(rows.get(rows.size() - 1).getAsJsonArray().get(1).getAsString()));
                }
            }
        } catch (IOException exception) { throw new IllegalStateException("cannot read pose clocks " + path, exception); }
    }

    Clock clock(String clip) {
        var clock = clocks.get(clip);
        if (clock == null || clock.length <= 0) throw new IllegalStateException("missing pose clock " + clip);
        return clock;
    }

    boolean has(String clip) { return clocks.containsKey(clip); }

    int landingContact(Identifier species) {
        if (model != null && model.has("flight")) return model.getAsJsonObject("flight").get("landing_contact").getAsInt();
        return object("/assets/" + species.getNamespace() + "/models/entity/" + species.getPath() + ".presentation.json")
                .get("landing_contact_tick").getAsInt();
    }

    private static JsonObject object(String path) {
        try (var input = PoseClips.class.getResourceAsStream(path)) {
            if (input == null) throw new IllegalStateException("missing presentation " + path);
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException exception) { throw new IllegalStateException("cannot read presentation " + path, exception); }
    }
}
