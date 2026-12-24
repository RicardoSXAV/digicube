package com.digicube.digimon;

import com.digicube.Constants;
import net.minecraft.resources.Identifier;

import java.util.Map;

/**
 * Shared attack mechanics and startup loading of the bundled JSON species catalog.
 * New species belong in the catalog and species JSON files, not in Java.
 */
public final class DigimonSpeciesBootstrap {

    private DigimonSpeciesBootstrap() {}

    /** Agumon's signature fireball: slow, hard-hitting, used whenever it is ready. */
    public static final DigimonAttack PEPPER_BREATH = new DigimonAttack(
            Constants.id("pepper_breath"), DigimonAttack.Kind.FIREBALL,
            1.5F, 100, 24, 12, 10.0, false);

    public static final DigimonAttack SPIRAL_TWISTER = new DigimonAttack(
            Constants.id("spiral_twister"), DigimonAttack.Kind.SPIRAL_FLAME,
            2.21F, 120, 34, 9, 6, false, null, null, .16);
    public static final DigimonAttack PIYORIN_ATTACK = new DigimonAttack(
            Constants.id("piyorin_attack"), DigimonAttack.Kind.WING_SLAP,
            .775F, 60, 12, 6, 2.75, true, null, null, .11);

    public static final DigimonAttack SPINNING_NEEDLE = new DigimonAttack(
            Constants.id("spinning_needle"), DigimonAttack.Kind.WIND_NEEDLES,
            .87F, 60, 18, 8, 6, false);
    public static final DigimonAttack GOD_TORNADO = new DigimonAttack(
            Constants.id("god_tornado"), DigimonAttack.Kind.WIND_TRAIL,
            1.32F, 160, 70, 6, 28, false);

    public static final DigimonAttack METEOR_WING = new DigimonAttack(
            Constants.id("meteor_wing"), DigimonAttack.Kind.FEATHER_VOLLEY,
            .55F, 64, 22, 10, 16, false);
    public static final DigimonAttack FIRE_FLAP = new DigimonAttack(
            Constants.id("fire_flap"), DigimonAttack.Kind.DIVING_WAVE,
            .22F, 78, 24, 11, 10, false);

    /** Shared baby-stage move: a small bubble stream every two seconds. */
    public static final DigimonAttack BUBBLE_BLOW = new DigimonAttack(
            Constants.id("bubble_blow"), DigimonAttack.Kind.BUBBLES,
            1.0F, 40, 24, 10, 8.0, false);

    /** Four seconds of continuous blue flame, then six seconds to refill an empty tank. */
    public static final DigimonAttack BLUE_BLASTER = new DigimonAttack(
            Constants.id("blue_blaster"), DigimonAttack.Kind.FLAME_STREAM,
            0.4F, 0, 100, 10, 8.0, false, AttackMotion.load(Constants.id("blue_blaster")),
            new AttackFuel(80, 120, 10), 0.0);

    /** A quick horn thrust, with no vanilla hurt impulse or extra knockback. */
    public static final DigimonAttack HORN_ATTACK = new DigimonAttack(
            Constants.id("horn_attack"), DigimonAttack.Kind.HORN_RAM,
            0.7F, 26, 22, 7, 2.3, false, AttackMotion.load(Constants.id("horn_attack")), null, 0.0);

    /** Gomamon gathers a homing school into a wave: modest damage, substantial displacement. */
    public static final DigimonAttack MARCHING_FISHES = new DigimonAttack(
            Constants.id("marching_fishes"), DigimonAttack.Kind.WATER_WAVE,
            0.55F, 90, 32, 14, 11.0, false, AttackMotion.load(Constants.id("marching_fishes")), null, 1.35);

    /** A quick alternating paw rake, with enough recovery for a clean planted pose. */
    public static final DigimonAttack CLAW_ATTACK = new DigimonAttack(
            Constants.id("claw_attack"), DigimonAttack.Kind.MELEE,
            0.65F, 22, 16, 6, 0.0, true);

    /** The shared moves species sheets may reference, by id. */
    public static final DigimonAttack ROCK_PUNCH = new DigimonAttack(
            Constants.id("rock_punch"), DigimonAttack.Kind.FIST,
            .42F, 24, 22, 9, 3.6, false, AttackMotion.load(Constants.id("rock_punch")), null, .25);

    public static final DigimonAttack TECTONIC_FIST = new DigimonAttack(
            Constants.id("tectonic_fist"), DigimonAttack.Kind.GROUND_WAVE,
            2.5F, 320, 84, 28, 7.5, false, AttackMotion.load(Constants.id("tectonic_fist")), null, 1.15);

    /**
     * A serpent's wrap (ConstrictionCoil): a strike from up to its range at its prey, then the coil round it, four squeezes
     * and the release. Its hit tick is the strike's own (contact); its duration the longest strike and the hold after it.
     */
    public static final DigimonAttack CONSTRICTION = new DigimonAttack(
            Constants.id("constriction"), DigimonAttack.Kind.CONSTRICTION,
            .08F, 200, ConstrictionCoil.DURATION, 0, 6.5, false);

    public static Map<Identifier, DigimonAttack> attacks() {
        var data = java.util.stream.Stream.of(AuthoredAttacks.all().stream().map(AuthoredAttacks.Definition::attack),
                KineticAttacks.all().stream().map(KineticAttacks.Definition::attack), ThrownAttacks.attacks().stream(),
                WhipAttacks.attacks().stream(), PounceAttacks.attacks().stream(), BreathAttacks.attacks().stream(),
                SpinAttacks.attacks().stream(), CompoundAttacks.attacks().stream(), CounterAttacks.attacks().stream()).flatMap(s -> s);
        return java.util.stream.Stream.concat(data, java.util.stream.Stream.of(PEPPER_BREATH, BUBBLE_BLOW,
                BLUE_BLASTER, HORN_ATTACK, MARCHING_FISHES, CLAW_ATTACK, ROCK_PUNCH, TECTONIC_FIST,
                CONSTRICTION, METEOR_WING, FIRE_FLAP, SPINNING_NEEDLE, GOD_TORNADO, SPIRAL_TWISTER, PIYORIN_ATTACK))
                .collect(java.util.stream.Collectors.toUnmodifiableMap(DigimonAttack::id, attack -> attack));
    }

    public static void registerBuiltIn() {
        var species = BundledSpeciesLoader.load(attacks());
        species.forEach(DigimonSpeciesRegistry::register);
        DigimonSpeciesRegistry.setCommandNames(BundledSpeciesLoader.loadCommandNames());

        Constants.LOG.info("Registered {} built-in Digimon species.", DigimonSpeciesRegistry.size());
    }

    /** One species as its bundled sheet defines it, ignoring any runtime tuning. */
    public static DigimonSpecies bundled(Identifier id) {
        return BundledSpeciesLoader.loadOne(id, attacks());
    }
}
