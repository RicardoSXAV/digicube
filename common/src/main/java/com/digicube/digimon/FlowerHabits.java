package com.digicube.digimon;

import com.digicube.Constants;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Species that stop for a flower ({@code data/digicube/flower_habits.json}, by species): they pick it, smell it, are happy
 * and plant it back where it grew ({@code FlowerGoal}). The clip is the catalog's {@code flower} in {@code ground_models.json}.
 */
public final class FlowerHabits {
    private static final Map<Identifier, Habit> HABITS = load();

    private FlowerHabits() {}

    /**
     * @param pick   tick of the clip the flower leaves the ground at
     * @param lower  tick it starts to bring the flower back down: a spot that has changed meanwhile is not planted
     * @param press  tick its claws press the flower into the ground and let go of it; it sways on its own until {@code plant}
     * @param plant  tick the flower is the ground's own again
     * @param length ticks the clip takes
     * @param bed    where the flower stands in the body's frame as the clip starts (blocks: x to its left, z ahead)
     * @param waits  ticks out in the world, at least and at most, between two flowers
     * @param chance chance a flower near it catches its eye once the wait is over, asked every {@code ask} ticks
     */
    public record Habit(int pick, int lower, int press, int plant, int length, Vec3 bed, int[] waits, float chance, int ask) {}

    public static Habit get(Identifier species) { return HABITS.get(species); }

    private static Map<Identifier, Habit> load() {
        try (var input = FlowerHabits.class.getResourceAsStream("/data/digicube/flower_habits.json")) {
            if (input == null) return Map.of();
            return parse(GsonHelper.parse(new InputStreamReader(input, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read flower habits", e);
        }
    }

    /** @throws IllegalArgumentException on numbers that make no habit */
    public static Map<Identifier, Habit> parse(JsonObject data) {
        var out = new LinkedHashMap<Identifier, Habit>();
        for (var entry : data.entrySet()) {
            var h = entry.getValue().getAsJsonObject();
            var bed = GsonHelper.getAsJsonArray(h, "bed");
            var waits = GsonHelper.getAsJsonArray(h, "wait");
            var habit = new Habit(GsonHelper.getAsInt(h, "pick"), GsonHelper.getAsInt(h, "lower"), GsonHelper.getAsInt(h, "press"), GsonHelper.getAsInt(h, "plant"),
                    GsonHelper.getAsInt(h, "length"),
                    new Vec3(bed.get(0).getAsDouble(), 0, bed.get(1).getAsDouble()), new int[]{waits.get(0).getAsInt(), waits.get(1).getAsInt()},
                    GsonHelper.getAsFloat(h, "chance"), GsonHelper.getAsInt(h, "ask"));
            if (habit.pick < 1 || habit.lower <= habit.pick || habit.press <= habit.lower || habit.plant < habit.press || habit.length < habit.plant || habit.waits[0] < 1 || habit.waits[1] < habit.waits[0]
                    || !(habit.chance > 0 && habit.chance <= 1) || habit.ask < 1)
                throw new IllegalArgumentException("Invalid flower habit " + entry.getKey());
            out.put(Constants.id(entry.getKey()), habit);
        }
        return Map.copyOf(out);
    }
}
