package com.digicube.digimon;

import com.digicube.Constants;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Moves that wait for a blow and answer it ({@code data/digicube/counter_attacks.json}, {@link DigimonAttack.Kind#COUNTER}).
 * The body takes a stance; while its window is open the first close body blow from a foe within reach does nothing, the
 * foe's attack is broken off, and the body strikes back with the {@code answer}, an authored attack no sheet names. A
 * window that closes on nothing ends in the {@code stumble}: the body trips, and is Exposed. The entity runs it
 * ({@code DigimonEntity}).
 *
 * <p>Only a body blow is answered ({@link #answers}): a shot, a breath, a bolt, a wave or a summoned strike goes through
 * the stance and hurts, and so does a blow from beyond the reach. One foe is answered a cast.
 */
public final class CounterAttacks {
    /**
     * @param attack  the move as a species sheet names it: its duration is the stance's length
     * @param from    the window's first tick
     * @param until   its last one
     * @param reach   blocks between the two bodies (box to box) within which a blow is answered
     * @param turn    degrees a tick the stance turns after its foe
     * @param answer  the authored attack it strikes back with
     * @param stumble the performance of a window that closed on nothing: a clip of that length, no blow
     * @param exposed ticks the stumble leaves the body itself Exposed
     */
    public record Definition(DigimonAttack attack, int from, int until, double reach, float turn, DigimonAttack answer, DigimonAttack stumble, int exposed) {
        /** Whether the window is open {@code tick} ticks into the stance. */
        public boolean open(int tick) { return tick >= from && tick <= until; }
    }

    private static final Map<Identifier, Definition> DEFINITIONS = load();

    private CounterAttacks() {}

    public static Definition get(DigimonAttack attack) { return attack == null ? null : DEFINITIONS.get(attack.id()); }
    public static boolean handles(DigimonAttack attack) { return attack != null && attack.kind() == DigimonAttack.Kind.COUNTER && get(attack) != null; }
    /** Every counter, for the species sheets to name. */
    public static List<DigimonAttack> attacks() { return DEFINITIONS.values().stream().map(Definition::attack).toList(); }

    /** Whether {@code attack} is the answer or the stumble of a counter, which starts where the stance left the body. */
    public static boolean followUp(DigimonAttack attack) {
        if (attack != null) for (Definition d : DEFINITIONS.values()) if (attack.id().equals(d.answer().id()) || attack.id().equals(d.stumble().id())) return true;
        return false;
    }

    /** The counter among {@code moves}, or null. */
    public static Definition of(List<DigimonAttack> moves) {
        for (DigimonAttack move : moves) if (handles(move)) return get(move);
        return null;
    }

    /** Whether {@code attack} strikes with the body itself (a claw, a fist, a horn, a tail, a dash, a leap), which a counter answers. */
    public static boolean answers(DigimonAttack attack) {
        if (attack == null) return false;
        return switch (attack.kind()) {
            case MELEE, FIST, HORN_RAM, POUNCE, RETREAT_KICK, WHIP, SPIN -> true;
            case BOX_SWEEP, BOX_BURST -> {
                var d = AuthoredAttacks.get(attack);
                if (d == null || d.anchored() || d.fires() || d.discharges() || d.grounded()) yield false;
                // a burst is an effect of its own (a blast), unless the body is what leaps or spins into the foe
                yield attack.kind() == DigimonAttack.Kind.BOX_SWEEP || d.leap() != null || d.effect() == null;
            }
            // a compound is judged by the form it casts, a counter by its answer (an authored sweep)
            default -> false;
        };
    }

    private static Map<Identifier, Definition> load() {
        try (var input = CounterAttacks.class.getResourceAsStream("/data/digicube/counter_attacks.json")) {
            if (input == null) return Map.of();
            return parse(GsonHelper.parse(new InputStreamReader(input, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read counter attacks", e);
        }
    }

    /**
     * Reads a counter catalog: {@code range} (how far from its foe the stance is taken), {@code cooldown}, {@code duration},
     * {@code window} ([first, last] tick), {@code reach}, {@code turn}, {@code answer} (an authored sweep) and
     * {@code stumble} ({@code clip}, {@code ticks}, {@code exposed}).
     * @throws IllegalArgumentException on anything it cannot run
     */
    public static Map<Identifier, Definition> parse(JsonObject data) {
        var result = new LinkedHashMap<Identifier, Definition>();
        for (var entry : data.entrySet()) {
            var id = Constants.id(entry.getKey());
            var c = entry.getValue().getAsJsonObject();
            var window = GsonHelper.getAsJsonArray(c, "window");
            int from = window.get(0).getAsInt(), until = window.get(1).getAsInt(), duration = GsonHelper.getAsInt(c, "duration");
            var answer = AuthoredAttacks.get(Constants.id(GsonHelper.getAsString(c, "answer")));
            if (answer == null || answer.attack().kind() != DigimonAttack.Kind.BOX_SWEEP || !answers(answer.attack()))
                throw new IllegalArgumentException(id + ": a counter answers with an authored sweep");
            var s = GsonHelper.getAsJsonObject(c, "stumble");
            int ticks = GsonHelper.getAsInt(s, "ticks"), exposed = GsonHelper.getAsInt(s, "exposed");
            double reach = GsonHelper.getAsDouble(c, "reach");
            float turn = GsonHelper.getAsFloat(c, "turn", 10);
            if (window.size() != 2 || from < 1 || until < from || until > duration || !(reach > 0 && reach <= 8) || !(turn >= 0) || exposed < 0)
                throw new IllegalArgumentException(id + ": a counter's window lies inside its stance");
            var attack = new DigimonAttack(id, DigimonAttack.Kind.COUNTER, answer.attack().power(), GsonHelper.getAsInt(c, "cooldown"),
                    duration, from, GsonHelper.getAsDouble(c, "range"), false);
            var stumble = new DigimonAttack(Constants.id(GsonHelper.getAsString(s, "clip")), DigimonAttack.Kind.COUNTER, answer.attack().power(),
                    ticks, ticks, 0, 0, false);
            result.put(id, new Definition(attack, from, until, reach, turn, answer.attack(), stumble, exposed));
        }
        return Collections.unmodifiableMap(result);
    }
}
