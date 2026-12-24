package com.digicube.digimon;

import com.digicube.Constants;
import net.minecraft.util.GsonHelper;

import java.util.List;
import java.util.TreeSet;

/**
 * Counters and open gauges as data, without a game: Muchomon's two moves, which blows of the whole catalog a counter answers,
 * and the malformed entries the catalogs refuse. Run from {@link SpeciesRegressionTest} after the species load.
 */
public final class CounterAttacksRegressionTest {
    /** Every attack a species casts (a compound by its forms) that a counter's stance answers; everything else goes through it. */
    private static final List<String> ANSWERED = List.of(
            "akinakes", "beast_king_fist_punch", "beet_horn", "claw", "claw_attack", "counter_slap_hit", "devil_bashing",
            "drill_shell", "fire_fist", "flipper_slap", "freeze_fang", "great_antler", "guardy_tusk", "hardest_punch",
            "headbutt", "heat_top", "horn_attack", "iron_tail", "jet_dash", "lion_sword_slash", "lion_sword_stab",
            "lizard_dance", "mochi_punch", "nine_tails", "petal_slam", "rock_punch", "scissors_execution",
            "tropical_beak_drop", "tropical_beak_jab", "tropical_beak_samba", "twice_arm");

    private CounterAttacksRegressionTest() {}

    public static void run() {
        var muchomon = DigimonSpeciesRegistry.getOrThrow(Constants.id("muchomon"));
        check(muchomon.stage() == DigimonStage.CHILD && muchomon.attribute() == DigimonAttribute.DATA
                && muchomon.attacks().stream().map(a -> a.id().getPath()).toList().equals(List.of("tropical_beak", "counter_slap")), "Muchomon's two moves");
        var beak = CompoundAttacks.get(muchomon.attacks().get(0));
        var gauge = beak.gauge();
        check(gauge.open() && !beak.gated() && gauge.capacity() == 3 && gauge.lapse() > 0 && gauge.tempo() > 1, "Tropical Beak opens on an empty gauge, which runs out and quickens the step");
        check(beak.forms().stream().map(f -> f.attack().id().getPath()).toList().equals(List.of("tropical_beak_drop", "tropical_beak_samba", "tropical_beak_jab"))
                && beak.forms().get(0).minGauge() == 3 && beak.forms().get(0).spend() && beak.forms().get(1).minGauge() == 1 && !beak.forms().get(1).spend()
                && beak.forms().get(2).minGauge() == 0, "its forms by the gauge, the strongest first; only the drop spends it");

        var counter = CounterAttacks.get(muchomon.attacks().get(1));
        check(CounterAttacks.of(muchomon.attacks()) == counter && counter.attack().kind() == DigimonAttack.Kind.COUNTER && !counter.open(counter.from() - 1)
                && counter.open(counter.from()) && counter.open(counter.until()) && !counter.open(counter.until() + 1), "Counter Slap's window");
        check(gauge.fill(counter.answer()) == gauge.capacity() && Launch.of(counter.answer()) != null, "a landed answer fills the gauge and throws its victim");
        check(CombatMark.of(counter.attack()) == CombatMark.EXPOSED && CombatMark.ticks(counter.attack()) == AuthoredAttacks.get(counter.answer()).expose()
                && CombatMark.of(muchomon.attacks().get(0)) == null, "a landed counter leaves Exposed, the beak nothing");
        check(CounterAttacks.followUp(counter.answer()) && CounterAttacks.followUp(counter.stumble()) && !CounterAttacks.followUp(counter.attack()),
                "the answer and the stumble carry on from the stance");
        check(CompoundAttacks.castables(muchomon.attacks()).stream().map(a -> a.id().getPath()).toList().equals(List.of("tropical_beak", "counter_slap",
                "tropical_beak_drop", "tropical_beak_samba", "tropical_beak_jab", "counter_slap_hit", "counter_slap_stumble")), "what he plays: his moves, their forms, the answer and the stumble");

        var answered = new TreeSet<String>();
        for (var species : DigimonSpeciesRegistry.all())
            for (var attack : CompoundAttacks.castables(species.attacks())) if (CounterAttacks.answers(attack)) answered.add(attack.id().getPath());
        check(answered.equals(new TreeSet<>(ANSWERED)), "the blows a counter answers: " + answered);

        refused("{\"x\": {\"range\": 4, \"cooldown\": 100, \"duration\": 30, \"window\": [5, 31], \"reach\": 2, \"answer\": \"counter_slap_hit\", \"stumble\": {\"clip\": \"y\", \"ticks\": 20, \"exposed\": 30}}}",
                "a window past the stance");
        refused("{\"x\": {\"range\": 4, \"cooldown\": 100, \"duration\": 30, \"window\": [5, 30], \"reach\": 2, \"answer\": \"pepper_breath\", \"stumble\": {\"clip\": \"y\", \"ticks\": 20, \"exposed\": 30}}}",
                "an answer that is no sweep");
        Constants.LOG.info("Counter attack checks passed: the stance, the open gauge and {} blows answered.", answered.size());
    }

    private static void refused(String text, String what) {
        try {
            CounterAttacks.parse(GsonHelper.parse(text));
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("the counter catalog took " + what);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
