package com.digicube.fabric.client.model;

import com.digicube.entity.ai.FlightPhase;
import com.digicube.fabric.client.render.DigimonRenderState;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Set;

/**
 * A flyer's body off the ground ({@code flight} in the model catalog; Kabuterimon), posed from the clips the catalog
 * names by convention and the way it carries itself on the wing ({@code FlightLook}, through the render state):
 * <ul>
 *   <li>postures on the body's own clock: {@code fly_hover}, {@code fly} (cruise), {@code fly_dash}, {@code fly_dive},
 *   {@code fly_brake}, mixed by the look's shares, and {@code fly_roll} tucked in through a barrel roll</li>
 *   <li>the wings alone on the wing clock: {@code wings_beat}, {@code wings_power} (a climb, a takeoff, a boost) and
 *   {@code wings_fold} (the dive's arrow, half of it through a roll), added over whatever the body does</li>
 *   <li>{@code takeoff} on the phase's clock as it leaves the ground (the wings opening into their beat), {@code land} on
 *   the descent itself as it comes in and on time from its touchdown ({@code landing_contact}), the wings folding back</li>
 *   <li>an attack cast on the wing plays its wing form ({@code <clip>_air}) over the posture, blending in and out</li>
 * </ul>
 * Then the whole body turns about the rider's seat ({@code pivot}, model px), so the rider stays where the first-person
 * camera is while the body swings under them: pitched along its path, banked into its turns and slides, and rolled once
 * round its length in a barrel roll.
 * <p>A body that never lands ({@code aloft} in the catalog's {@code flight}; Airdramon) has no {@code takeoff} and no
 * {@code land}. With {@code beat_clock} the postures play on the wing clock too, so a body heaved by each beat stays in
 * step with its wings. Clips a model may add: {@code wings_glide}, the wings held spread, by the look's glide;
 * {@code fly_low}, the hover with the ground near, by the look's low share of the hover and the flare; {@code fly_face}, played over
 * every posture on the body's own clock (a blink).
 */
final class FlightPose {
    /**
     * @param pivot the point the body turns about (model px, the rider's seat); {@code contact} the land clip's touchdown
     * tick; {@code leans} each posture's lean (degrees forward, in {@link #POSTURES}' order): not in the clips, the body is
     * turned about the pivot by the postures' mix of it, so mixing them never moves the seat
     */
    record Spec(Vector3f pivot, float contact, String wingPrefix, float[] leans, float wingFrom, float wingIn, float wingOut,
                float groundOut, boolean aloft, boolean beatClock) {
        /** The shared wing and ground timings: the beat comes in from the takeoff's first tick over three, fades over six. */
        Spec(Vector3f pivot, float contact, String wingPrefix, float[] leans) {
            this(pivot, contact, wingPrefix, leans, 1, WING_IN, WING_OUT, 0);
        }

        /** A flyer that takes off and comes down, its postures on the body's own clock. */
        Spec(Vector3f pivot, float contact, String wingPrefix, float[] leans, float wingFrom, float wingIn, float wingOut, float groundOut) {
            this(pivot, contact, wingPrefix, leans, wingFrom, wingIn, wingOut, groundOut, false, false);
        }
    }

    private static final String[] POSTURES = {"fly_hover", "fly", "fly_dash", "fly_dive", "fly_brake", "fly_roll"};
    private static final float WING_IN = 3, WING_OUT = 6;

    /**
     * The share of the ground's pose a takeoff keeps at its tick {@code t}: all of it at the start, none after the catalog's
     * {@code ground_out} ticks (0: the takeoff clip takes the body at once). A body that was walking or turning when it took
     * off hands its legs over to the takeoff instead of snapping to its first pose.
     */
    float groundShare(DigimonRenderState s) {
        if (feathers != null && s.flightPhase == FlightPhase.LANDING) return feathers.groundShare(s);
        if (s.quickLanding && s.flightPhase == FlightPhase.LANDING)
            return smooth((s.flightPhaseTime - 1) / Math.max(1, spec.wingOut() - 1));
        if (s.flightPhase != FlightPhase.TAKEOFF || spec.groundOut() <= 0) return 0;
        return 1 - smooth(s.flightPhaseTime / spec.groundOut());
    }

    private final Spec spec;
    private final NativeAnimationSet animations;
    private final ModelPart root;
    private final Set<ModelPart> wings, trunk;
    private final FeatherPose feathers;
    boolean feathered() { return feathers != null; }
    private final java.util.Map<String, Boolean> keysWings = new java.util.HashMap<>();

    FlightPose(Spec spec, NativeAnimationSet animations, ModelPart root) {
        this.spec = spec;
        this.animations = animations;
        this.root = root;
        this.wings = animations.partsNamed(spec.wingPrefix());
        trunk = animations.partsNamed("");
        trunk.removeAll(wings);
        feathers = animations.has("wings_clear") ? new FeatherPose(spec, animations, root) : null;
        for (String clip : POSTURES) if (!animations.has(clip)) throw new IllegalArgumentException("A flyer needs the clip " + clip);
        for (String clip : spec.aloft() ? new String[]{"wings_beat", "wings_power", "wings_fold"} : new String[]{"wings_beat", "wings_power", "wings_fold", "takeoff", "land"})
            if (!animations.has(clip)) throw new IllegalArgumentException("A flyer needs the clip " + clip);
        glides = animations.has("wings_glide");
        lows = animations.has("fly_low");
        face = animations.has("fly_face");
    }

    /** The clips this model adds to a flyer's set. */
    private final boolean glides, lows, face;

    /** Whether this pose takes the body: it is off the ground, or taking off or landing. */
    static boolean applies(DigimonRenderState s) { return s.flightPhase != FlightPhase.GROUNDED; }

    /** The lean (degrees forward) the postures posed this frame give the body: their mix of the catalog's leans. */
    private float lean;
    /** What the body was turned by this frame besides the postures' lean (degrees): its path's pitch, its bank, a roll. */
    private float pathPitch, bank, spin;

    /**
     * How the rider tips with the body this frame (degrees nose down, right side down), as {@code rider.lean} shares
     * the pitch and the bank: along the path and into the turns, and once round with a barrel roll. Never with the
     * postures' lean, which is the body's own carriage under the seat: a dive posture's lean on top of a steep path tips
     * the body past upright, and read off the body that came out as the rider rolled upside down.
     */
    float[] riderLean(float pitchShare, float rollShare) {
        if (feathers != null) return feathers.lean(pitchShare, rollShare);
        return new float[]{pathPitch * pitchShare, -(bank * rollShare + spin)};
    }

    /** The whole pose for this frame; {@code attackBlendIn}/{@code Out} are the catalog's attack blends (ticks). */
    void pose(DigimonRenderState s, float attackBlendIn, float attackBlendOut) {
        pose(s, attackBlendIn, attackBlendOut, 1);
    }

    /** As {@link #pose(DigimonRenderState, float, float)}, every layer weighted by {@code weight} (the ground keeps the rest). */
    void pose(DigimonRenderState s, float attackBlendIn, float attackBlendOut, float weight) {
        if (feathers != null) {
            feathers.pose(s, weight, attackClip(s), attackBlendIn, attackBlendOut);
            return;
        }
        if (s.wind!=null) {
            wind(s);
            return;
        }
        float t = s.flightPhaseTime, age = s.ageInTicks, wing = s.wingClock;
        String attack = attackClip(s);
        float attackTick = attack == null ? 0 : s.attackAnimation.getTimeInMillis(s.ageInTicks) / 50F;
        float aw = 0;
        if (attack != null) {
            aw = 1;
            if (attackBlendIn > 0) aw = Math.min(aw, attackTick / attackBlendIn);
            if (attackBlendOut > 0) aw = Math.min(aw, (animations.length(attack) - attackTick) / attackBlendOut);
            aw = smooth(aw);
        }
        float keep = (1 - aw) * weight;
        aw *= weight;
        // the wings: how much of the beat they carry (folded at rest on the ground)
        // (a body that never lands has no takeoff and no landing: whatever phase it is told, it is flying)
        var phase = spec.aloft() ? FlightPhase.FLYING : s.flightPhase;
        float wingWeight = switch (phase) {
            case TAKEOFF -> smooth((t - spec.wingFrom()) / spec.wingIn());
            case LANDING -> 1 - smooth(t / spec.wingOut());
            default -> 1;
        };
        float roll = Math.abs(s.swimRoll) / 360F, tuck = roll > 0 ? Mth.sin(roll * Mth.PI) : 0;
        lean = 0;
        switch (phase) {
            case TAKEOFF -> {
                float fly = s.quickLanding ? smooth((t - spec.groundOut()) /
                        Math.max(1, animations.length("takeoff") - spec.groundOut())) : 0;
                animations.apply("takeoff", t, keep * (1 - fly));
                if (fly > 0) postures(s, wing, keep * fly, tuck);
            }
            case LANDING -> animations.apply("land", spec.contact() + t, keep);
            case APPROACH -> {
                float landed = smooth(s.flightLandingProgress);
                postures(s, spec.beatClock() ? wing : age, keep * (1 - landed), tuck);
                animations.apply("land", spec.contact() * s.flightLandingProgress, keep * landed);
            }
            default -> postures(s, spec.beatClock() ? wing : age, keep, tuck);
        }
        if (face) animations.apply("fly_face", age, keep);
        if (attack != null) {
            animations.apply(attack, attackTick, aw);
            // a wing form that does not key the wings leaves them beating
            if (!keysWings.computeIfAbsent(attack, c -> animations.keyed(c).stream().anyMatch(wings::contains))) wingLayer(s, wing, wingWeight * aw, tuck);
        }
        wingLayer(s, wing, wingWeight * keep, tuck);
        // the body turns about the seat: along its path, into its turns, round in a roll; an attack owns the body (a
        // pounce's own line pitches it instead)
        float air = phase == FlightPhase.TAKEOFF ? smooth((t - 2) / (s.quickLanding ? 4 : 6)) : phase == FlightPhase.LANDING ? 0
                : phase == FlightPhase.APPROACH ? 1 - smooth(s.flightLandingProgress) : 1;
        pathPitch = (s.flightPitch * keep - s.pouncePitch * aw) * air;
        bank = s.flightBank * keep * air;
        spin = s.swimRoll;
        float pitch = pathPitch + lean;
        if (pitch != 0 || bank != 0 || spin != 0) turnAboutSeat(pitch, bank + spin);
    }

    /** The wrists can cast while the spine continues drawing. Keep path pitch and bank about the saddle. */
    private void wind(DigimonRenderState s) {
        var now = s.wind.pose();
        var prior = s.lastWind==null ? com.digicube.entity.WindPose.NONE : s.lastWind.pose();
        // Blend two complete samples, including at draw -> whip, a cancellation or a missing update.
        // The passive beat keeps running under both. Sampling only the new clock repeats tick zero.
        float u = s.windPartial;
        float body = Mth.lerp(u,prior.shotBody()+prior.callBody()+prior.heldBody(),
                now.shotBody()+now.callBody()+now.heldBody());
        float arms = Mth.lerp(u,prior.shotWeight()+prior.callWings()+prior.heldWings(),
                now.shotWeight()+now.callWings()+now.heldWings());
        float tuck = Mth.sin(Math.abs(s.swimRoll)*Mth.PI/360);
        lean = 0;
        postures(s,s.wingClock,1-body,tuck);
        if (face) animations.apply("fly_face",s.ageInTicks,1-body);
        wingLayer(s,s.wingClock,1-arms,tuck);
        overlay(prior,1-u);
        overlay(now,u);
        // Keep the pilot's pitch and bank in control. The server's release angle matters at the wrist.
        float align = Mth.lerp(u,prior.shotWeight(),now.shotWeight());
        var before = s.lastWind==null ? s.wind : s.lastWind;
        bank = Mth.lerp(align,s.flightBank,Mth.lerp(u,before.bank(),s.wind.bank()));
        pathPitch = Mth.lerp(align,s.flightPitch,Mth.lerp(u,before.pitch(),s.wind.pitch()));
        spin = s.swimRoll;
        turnAboutSeat(pathPitch+lean,bank+spin);
    }

    private void overlay(com.digicube.entity.WindPose pose, float weight) {
        if (weight<=0) return;
        animations.apply(pose.shot(),pose.needle(),weight*pose.shotWeight());
        if (pose.held()>=0) {
            animations.apply("god_tornado",pose.held(),weight*pose.heldBody(),trunk);
            animations.apply("god_tornado",pose.held(),weight*pose.heldWings(),wings);
        }
        animations.apply(pose.storm(),pose.stormTick(),weight*pose.callBody(),trunk);
        animations.apply(pose.storm(),pose.stormTick(),weight*pose.callWings(),wings);
    }

    /** The attack clip this frame: the wing form when it was cast on the wing and the model has one; null for none. */
    private String attackClip(DigimonRenderState s) {
        if (s.fledgling != null || s.attackAnimationName == null || !s.attackAnimation.isStarted()) return null;
        if (s.wingWave()) return s.wingStroke.clip(s.attackAir);
        String clip = s.attackAnimationName;
        if (s.attackAir && animations.has(clip + "_air")) clip = clip + "_air";
        return animations.has(clip) ? clip : null;
    }

    /** The postures mixed by the flight's shares, on the body's own clock. */
    private void postures(DigimonRenderState s, float age, float weight, float tuck) {
        if (weight <= 0) return;
        float dive = Math.clamp(s.flightDive, 0, 1), rest = 1 - dive;
        float brake = Math.clamp(s.flightBrake, 0, 1) * rest; rest -= brake;
        float dash = Math.clamp(s.flightDash, 0, 1) * rest; rest -= dash;
        float cruise = Math.clamp(s.flightCruise, 0, 1) * rest; rest -= cruise;
        float hover = rest;
        float body = weight * (1 - tuck);
        // with the ground near, the low posture takes the hover's share and the flare's: both hang the body under it
        float near = lows ? Math.clamp(s.flightLow, 0, 1) : 0, low = near * (hover + brake) * body;
        float[] shares = {hover * body * (1 - near), cruise * body, dash * body, dive * body, brake * body * (1 - near), weight * tuck};
        for (int i = 0; i < POSTURES.length; i++) {
            if (shares[i] <= 0) continue;
            animations.apply(POSTURES[i], age, shares[i]);
            lean += shares[i] * spec.leans()[i];
        }
        if (low > 0) { animations.apply("fly_low", age, low); lean += near * body * (hover * spec.leans()[0] + brake * spec.leans()[4]); }
    }

    /** The four wings on the wing clock: beating, beating hard, or folded back into the dive's arrow. */
    private void wingLayer(DigimonRenderState s, float clock, float weight, float tuck) {
        if (weight <= 0) return;
        float fold = Math.clamp(Math.max(s.flightDive, tuck * .6F), 0, 1);
        float power = Math.clamp(s.flightPower, 0, 1) * (1 - fold);
        float glide = glides ? Math.clamp(s.flightGlide, 0, 1) * (1 - fold - power) : 0;
        animations.apply("wings_fold", clock, weight * fold, wings);
        animations.apply("wings_power", clock, weight * power, wings);
        if (glide > 0) animations.apply("wings_glide", clock, weight * glide, wings);
        animations.apply("wings_beat", clock, weight * (1 - fold - power - glide), wings);
    }

    /** Turn the whole body about the seat: pitch (degrees, nose down) then roll (degrees, the left side down). */
    private void turnAboutSeat(float pitchDegrees, float rollDegrees) {
        var p = spec.pivot();
        var turn = new Matrix4f().translate(p.x, p.y, p.z)
                .rotateZ(rollDegrees * Mth.DEG_TO_RAD).rotateX(pitchDegrees * Mth.DEG_TO_RAD)
                .translate(-p.x, -p.y, -p.z);
        var current = new Matrix4f().translate(root.x, root.y, root.z).rotate(new Quaternionf().rotationZYX(root.zRot, root.yRot, root.xRot));
        var result = turn.mul(current);
        var position = result.getTranslation(new Vector3f());
        var angles = result.getUnnormalizedRotation(new Quaternionf()).getEulerAnglesZYX(new Vector3f());
        root.setPos(position.x, position.y, position.z);
        root.setRotation(angles.x, angles.y, angles.z);
    }

    private static float smooth(float v) { float x = Math.clamp(v, 0, 1); return x * x * (3 - 2 * x); }
}
