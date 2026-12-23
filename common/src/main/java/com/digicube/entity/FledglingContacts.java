package com.digicube.entity;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Baked model-space points in blocks, sampled eight times per tick from the attack clips. */
public final class FledglingContacts {
    private static final Map<String, double[][]> TRACKS = load();
    private FledglingContacts() {}

    private static Map<String, double[][]> load() {
        try (var in = FledglingContacts.class.getResourceAsStream("/data/digicube/fledgling_contacts.json")) {
            if (in == null) throw new IllegalStateException("Missing fledgling contacts");
            return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, double[][]>>() {});
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static Vec3 local(String clip, double age) {
        var rows = TRACKS.get(clip);
        double index = Math.clamp(age * 8, 0, rows.length - 1);
        int i = (int) index;
        double[] a = rows[i], b = rows[Math.min(i + 1, rows.length - 1)];
        return new Vec3(a[0],a[1],a[2]).lerp(new Vec3(b[0],b[1],b[2]), index-i);
    }
}
