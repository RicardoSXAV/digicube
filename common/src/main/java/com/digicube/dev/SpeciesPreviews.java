package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.platform.Services;
import net.minecraft.util.GsonHelper;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;

/**
 * Bodies that can be looked at before they are part of the game: a sheet and a model, registered in a development
 * environment alone and left out of the species catalog, so nothing spawns, scans or evolves into them. Play their clips
 * with {@link ClipViewer}. Only the clip viewer scenario needs these sheets.
 */
public final class SpeciesPreviews {
    private SpeciesPreviews() {}

    /** The order in each tour is the order of the clips in the file. Durations are in game ticks. */
    public static Map<String, SequencedMap<String, Integer>> tours() {
        var tours = new LinkedHashMap<String, SequencedMap<String, Integer>>();
        try (var input = SpeciesPreviews.class.getResourceAsStream("/data/digicube/clip_previews.json")) {
            if (input == null) throw new IllegalStateException("Missing preview tours");
            var data = GsonHelper.parse(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (var entry : data.entrySet()) {
                var clips = new LinkedHashMap<String, Integer>();
                for (var clip : entry.getValue().getAsJsonObject().entrySet()) {
                    int ticks = GsonHelper.convertToInt(clip.getValue(), clip.getKey());
                    if (ticks <= 0) throw new IllegalArgumentException("Invalid preview length for " + clip.getKey());
                    clips.put(clip.getKey(), ticks);
                }
                if (!clips.containsKey("idle")) throw new IllegalArgumentException("Missing idle for " + entry.getKey());
                tours.put(entry.getKey(), clips);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read preview tours", e);
        }
        return tours;
    }

    /** Registers the previews after the catalog and everything that checks it. */
    public static void register() {
        String scenario = System.getenv("DIGICUBE_SCENARIO");
        if (!Services.PLATFORM.isDevelopmentEnvironment() || System.getenv("DIGICUBE_CLIENT_SCENARIO") != null
                || scenario != null && !scenario.equals("clip_viewer_checks")) return;
        int count = 0;
        for (String name : tours().keySet()) {
            var id = Constants.id(name);
            if (DigimonSpeciesRegistry.get(id).isPresent()) continue;
            DigimonSpeciesRegistry.register(DigimonSpeciesBootstrap.bundled(id));
            count++;
        }
        Constants.LOG.info("Registered {} species to preview.", count);
    }
}
