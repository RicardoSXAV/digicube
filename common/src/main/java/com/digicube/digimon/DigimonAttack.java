package com.digicube.digimon;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * One move a species can use in combat -- the shared, immutable definition.
 *
 * <p>Species order is the fallback priority for ready, reachable moves. A frost bite
 * paired with a frost stream instead plans a combo from target status, fuel and range.
 *
 * <p>Timing is in ticks (20 per second). The animation on the client is looked up by
 * {@code id().getPath()} (plus {@code _mirrored} for the alternate side), so the clip
 * must carry the same name as the attack id.
 *
 * @param id             unique id, e.g. {@code digicube:pepper_breath}
 * @param kind           how the hit is delivered
 * @param power          multiplier on the entity's attack-damage attribute
 * @param cooldownTicks  ticks from the start of one use until the next one may start
 * @param durationTicks  length of the animation; the entity holds still for this long
 * @param hitTick        tick within the animation when the damage lands / projectile leaves
 * @param range          blocks; melee uses the vanilla reach test instead
 * @param alternateSides whether consecutive uses mirror the animation (left claw, right claw)
 * @param motion         optional authored origin, contact and movement profile
 * @param fuel           fuel timing for a sustained attack, otherwise null
 * @param knockback      extra impulse for horn contact; zero also suppresses vanilla hurt knockback
 */
public record DigimonAttack(
        Identifier id,
        Kind kind,
        float power,
        int cooldownTicks,
        int durationTicks,
        int hitTick,
        double range,
        boolean alternateSides,
        AttackMotion motion,
        AttackFuel fuel,
        double knockback
) {

    public DigimonAttack {
        Objects.requireNonNull(id, "attack id");
        Objects.requireNonNull(kind, "attack kind");
        if (hitTick < 0 || hitTick >= durationTicks) {
            throw new IllegalArgumentException(id + ": hitTick must lie inside the animation");
        }
        if ((fuel == null ? cooldownTicks < durationTicks : cooldownTicks != 0)
                || !Float.isFinite(power) || power <= 0 || !Double.isFinite(range) || range < 0
                || !Double.isFinite(knockback) || knockback < 0) {
            throw new IllegalArgumentException(id + ": invalid power, cooldown or range");
        }
        if ((kind == Kind.HORN_RAM || kind == Kind.FLAME_STREAM || kind == Kind.WATER_WAVE
                || kind == Kind.POUNCE || kind == Kind.FROST_STREAM || kind == Kind.GROUND_WAVE || kind == Kind.FIST || kind == Kind.BOX_SWEEP || kind == Kind.BOX_BURST || kind == Kind.KINETIC_SHOT || kind == Kind.RETREAT_KICK)
                && (motion == null || motion.frames().size() != durationTicks * motion.samplesPerTick() + 1)) {
            throw new IllegalArgumentException(id + ": missing or mismatched attack motion");
        }
        // A tank smaller than the authored window simply ends emission early, into the exhale.
        if ((kind == Kind.FLAME_STREAM || kind == Kind.FROST_STREAM) != (fuel != null)
                || fuel != null && (motion.activeFrom() != hitTick
                || motion.activeUntil() - motion.activeFrom() + 1 < fuel.capacityTicks())) {
            throw new IllegalArgumentException(id + ": fuel must fit the sustained motion interval");
        }
    }

    /** Authored one-shot moves retain their original impulse. */
    public DigimonAttack(Identifier id, Kind kind, float power, int cooldownTicks, int durationTicks,
                         int hitTick, double range, boolean alternateSides, AttackMotion motion) {
        this(id, kind, power, cooldownTicks, durationTicks, hitTick, range, alternateSides, motion,
                null, kind == Kind.HORN_RAM ? 1.1 : 0.0);
    }

    /** Existing moves without authored contact trajectories. */
    public DigimonAttack(Identifier id, Kind kind, float power, int cooldownTicks, int durationTicks,
                         int hitTick, double range, boolean alternateSides) {
        this(id, kind, power, cooldownTicks, durationTicks, hitTick, range, alternateSides, null);
    }

    /** How an attack reaches its target. */
    public enum Kind {
        /** Damage applied directly when the target is within melee reach on the hit tick. */
        MELEE,
        SPIRAL_FLAME, WING_SLAP,
        /** A {@link com.digicube.entity.PepperBreathEntity} fireball launched on the hit tick. */
        FIREBALL,
        /** Eight independent ballistic projectiles. Misses can be ignited by a diving wave. */
        FEATHER_VOLLEY,
        /** Two converging wingtip missiles, steered by bank at release. */
        WIND_NEEDLES,
        /** A vortex following a drawn tail path, or a short frontal sweep on a tap. */
        WIND_TRAIL,
        /** A descending wing strike, or a recoil on foot, with an expanding thermal front. */
        DIVING_WAVE,
        /** A non-burning bubble volley launched on the hit tick. */
        BUBBLES,
        /** Collision-safe forward movement and swept contact along the authored horn. */
        HORN_RAM,
        /** Continuous non-burning flame, paid for with a per-entity fuel reserve. */
        FLAME_STREAM,
        /** A broad homing wave carrying fish, with a single low-damage knockback impact. */
        WATER_WAVE,
        /** A dash along its line that ends in a bite on the first body its jaws meet ({@link PounceAttacks}). */
        POUNCE,
        /** Fueled frost: a stream that charges Cold, or a breath of puffs that builds Freeze ({@link BreathAttacks}). */
        FROST_STREAM,
        /** A collision-checked finite-body wrap, a brief hold, and periodic damage. */
        CONSTRICTION,
        /** Swept contact from an authored fist, without root travel. */
        FIST,
        /** Delayed ground-supported spikes, with one hit per opponent per cast. */
        GROUND_WAVE,
        /** Finite native cuboid sweep, one hit per opponent. */
        BOX_SWEEP,
        /** Finite native burst with authored expanding volumes and bounded pulses. */
        BOX_BURST,
        /** An aimed, non-burning projectile whose authored cuboids sweep the world. */
        KINETIC_SHOT,
        /** A supported retreat with a conditional, once-per-opponent hoof strike. */
        RETREAT_KICK,
        /** A weapon thrown out along a curve that comes back to a fixed point, to be caught there or lost ({@link ThrownAttacks}). */
        RETURNING_THROW,
        /** A projectile formed in the hands and held to grow heavier before a ballistic throw ({@link ThrownAttacks}). */
        CHARGED_THROW,
        /** A long arm drawn back, coiled and lashed out on a spring; the swept arm strikes what it meets ({@link WhipAttacks}). */
        WHIP,
        /** Withdrawn into the shell, spun up while held and let go: the spinning shell strikes what it runs into ({@link SpinAttacks}). */
        SPIN,
        /** Casts forms of other families by reach and the air, behind a drawn weapon's stance or a filled gauge ({@link CompoundAttacks}). */
        COMPOUND,
        /** A stance that turns the first close blow thrown at it into an answer of its own ({@link CounterAttacks}). */
        COUNTER
    }

    /** Clip name for this attack, e.g. {@code claw} or {@code claw_mirrored}. */
    public String animationName(boolean mirrored) {
        return mirrored ? id.getPath() + "_mirrored" : id.getPath();
    }

    public boolean isRanged() {
        return kind == Kind.SPIRAL_FLAME || windCast() || kind == Kind.FEATHER_VOLLEY || kind == Kind.FIREBALL || kind == Kind.BUBBLES
                || kind == Kind.FLAME_STREAM || kind == Kind.FROST_STREAM || kind == Kind.WATER_WAVE || kind == Kind.GROUND_WAVE || kind == Kind.BOX_BURST || kind == Kind.KINETIC_SHOT
                || kind == Kind.RETURNING_THROW || kind == Kind.CHARGED_THROW
                // a compound reaches as far as its furthest form: a sword's with a shot beside it is ranged
                || kind == Kind.COMPOUND && CompoundAttacks.ranged(id);
    }

    public boolean fledglingCast() { return kind == Kind.SPIRAL_FLAME || kind == Kind.WING_SLAP; }

    public boolean windCast() { return kind == Kind.WIND_NEEDLES || kind == Kind.WIND_TRAIL; }

    public boolean featherCast() {
        return kind == Kind.FEATHER_VOLLEY || kind == Kind.DIVING_WAVE;
    }

    /** Whole-body attacks hold a common visual and physical facing. */
    public boolean locksBodyFacing() {
        return fledglingCast() || featherCast() || kind == Kind.BUBBLES || kind == Kind.COUNTER || kind == Kind.CONSTRICTION || kind == Kind.FIREBALL || motion != null;
    }
}
