package com.digicube.fabric.client.model;

import com.digicube.entity.ai.FlightPhase;
import com.digicube.fabric.client.render.DigimonRenderState;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Articulated wings. A launch and a touchdown each contain the complete pose, including the folding joints. */
final class FeatherPose {
    private final FlightPose.Spec spec;
    private final NativeAnimationSet clips;
    private final ModelPart root;
    private float pitch, bank, roll;

    FeatherPose(FlightPose.Spec spec, NativeAnimationSet clips, ModelPart root) {
        this.spec = spec;
        this.clips = clips;
        this.root = root;
        for (String name : new String[]{"wings_coast", "air_blink", "wings_clear", "takeoff", "land"})
            if (!clips.has(name)) throw new IllegalArgumentException("Missing feathered flight pose " + name);
    }

    float groundShare(DigimonRenderState s) {
        if (s.flightPhase != FlightPhase.LANDING) return 0;
        float end = clips.length("land") - spec.contact();
        return ease((s.flightPhaseTime - end + 4) / 4);
    }

    void pose(DigimonRenderState s, float weight, String attack, float blendIn, float blendOut) {
        float t = s.flightPhaseTime;
        float air = switch (s.flightPhase) {
            case TAKEOFF -> ease((t - spec.wingFrom()) / spec.wingIn());
            case APPROACH, FLYING -> 1 - ease(s.flightLandingProgress);
            case LANDING -> 0;
            default -> 1;
        };
        if (s.flightPhase == FlightPhase.TAKEOFF) clips.apply("takeoff", t, weight * (1 - air));
        else if (air < 1) {
            float at = s.flightPhase == FlightPhase.LANDING ? spec.contact() + t : spec.contact() * s.flightLandingProgress;
            clips.apply("land", at, weight * (1 - air));
        }
        roll = s.swimRoll;
        float tuck = ease(Math.min(Math.abs(roll), 360 - Math.abs(roll)) / 96);
        float beat = s.wingClock;
        float tick = attack == null ? 0 : s.attackAnimation.getTimeInMillis(s.ageInTicks) / 50F;
        float cast = attack == null ? 0 : ease(tick / Math.max(1, blendIn))
                * ease((clips.length(attack) - tick) / Math.max(1, blendOut));
        float free = weight * air * (1 - cast);
        float dive = s.flightDive * (1 - tuck);
        float flare = s.flightBrake * (1 - tuck - dive);
        float travel = 1 - tuck - dive - flare;
        clips.apply("fly_roll", beat, free * tuck);
        clips.apply("fly_dive", beat, free * dive);
        clips.apply("fly_brake", beat, free * flare);
        clips.apply("fly_dash", beat, free * travel * s.flightDash);
        travel *= 1 - s.flightDash;
        clips.apply("fly", beat, free * travel * s.flightCruise);
        clips.apply("fly_hover", beat, free * travel * (1 - s.flightCruise));
        // Give the downstroke room on the inside of a turn. Keep the wrist raised near the ground.
        float clear = ease(s.flightLow + Math.abs(s.flightBank) / 80 * (1 - ease(s.flightGround / 9)));
        float fold = tuck + dive;
        float spread = free * (1 - fold);
        clips.apply("wings_fold", beat, free * fold);
        clips.apply("wings_coast", beat, spread * s.flightGlide);
        spread *= 1 - s.flightGlide;
        clips.apply("wings_clear", beat, spread * clear);
        spread *= 1 - clear;
        clips.apply("wings_power", beat, spread * s.flightPower);
        clips.apply("wings_beat", beat, spread * (1 - s.flightPower));
        clips.apply("air_blink", s.ageInTicks, weight);
        if (cast > 0) clips.apply(attack, tick, weight * air * cast);
        // Keep the path through the gather, then level the shoulders for the downstroke close to the floor.
        float level = cast * ease((tick - 5) / 5);
        pitch = s.flightPitch * air * (1 - level * Math.max(s.flightLow, .42F));
        if (s.wingWave()) {
            float target = s.wingStroke == com.digicube.entity.WingStroke.FORWARD
                    ? Math.clamp(s.attackAimPitch * .66F, -34, 32) * (1 - s.flightLow) : 0;
            pitch = Mth.lerp(level, pitch, target);
        }
        bank = s.flightBank * air * (1 - tuck) * (1 - .8F * level);
        // The roll axis is the flight path. Rotate the model and the seat in the same order.
        var pivot = spec.pivot();
        var rotation = new Quaternionf().rotationX(pitch * Mth.DEG_TO_RAD).rotateZ((bank + roll) * Mth.DEG_TO_RAD);
        var pos = new Vector3f(root.x, root.y, root.z).sub(pivot).rotate(rotation).add(pivot);
        var angles = rotation.rotateZYX(root.zRot, root.yRot, root.xRot).getEulerAnglesZYX(new Vector3f());
        root.setPos(pos.x, pos.y, pos.z);
        root.setRotation(angles.x, angles.y, angles.z);
    }

    float[] lean(float along, float across) { return new float[]{pitch * along, -(bank * across + roll)}; }

    private static float ease(float value) {
        float t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
