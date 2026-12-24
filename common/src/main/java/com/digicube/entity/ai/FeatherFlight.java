package com.digicube.entity.ai;

import com.digicube.digimon.AerialMount;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A flapping flyer. The velocity carries the kinetic energy and the last climb angle between strokes. */
public final class FeatherFlight {
    private FeatherFlight() {}

    /** Rotate the nose first. Lateral acceleration limits the rate of a coordinated turn at speed. */
    static float heading(AerialMount p, float yaw, float aim, double speed) {
        double authority = Math.clamp(p.cruiseSpeed() / Math.max(.01, speed), p.agility().fastTurn(), 1);
        float limit = (float) (p.turnDegrees() * authority);
        return yaw + Mth.clamp(Mth.wrapDegrees(aim - yaw) * .34F, -limit, limit);
    }

    /** Spring from the feet, then finish the power stroke. Keep the speed of a running start. */
    static Vec3 launch(AerialMount p, Vec3 v, float tick, Vec3 forward) {
        double u = Math.clamp((tick - p.liftTick()) / (p.takeoffTicks() - p.liftTick()), 0, 1);
        double thrust = .64 + .52 * Math.sin(Math.PI * Math.min(1, u * 1.6)) - .36 * u;
        Vec3 run = new Vec3(v.x, 0, v.z).lerp(forward, .04 + .13 * u);
        return new Vec3(run.x, thrust * p.climbSpeed(), run.z);
    }

    /** A waypoint already incorporates navigation clearance and the arrival radius. */
    static Vec3 follow(AerialMount p, Vec3 v, Vec3 desired) {
        double speed = desired.length();
        if (speed < .04) return approach(v, desired, p.braking());
        double dot = v.dot(desired) / (speed * Math.max(.01, v.length()));
        return approach(v, desired, p.acceleration() + (p.braking() - p.acceleration()) * (.5 - .5 * dot));
    }

    /** Convert a little of the remaining airspeed to lift before the toes meet the surface. */
    static Vec3 settle(AerialMount p, Vec3 v, double height) {
        double down = Math.min(p.descendSpeed(), .035 + .12 * height);
        return approach(v, new Vec3(0, -down, 0), p.braking());
    }

    /** Flight step in blocks per tick. Positive pitch aims down. The back key flares to a stop. */
    public static Vec3 fly(AerialMount p, Vec3 v, float yaw, float pitch, float drive, float sideways,
                           AerialInput keys, double height) {
        if (keys.brake()) return arrest(approach(v, Vec3.ZERO, p.braking()), height);
        var a = p.agility();
        double y = Math.toRadians(yaw);
        Vec3 ahead = new Vec3(-Math.sin(y), 0, Math.cos(y));
        Vec3 left = new Vec3(Math.cos(y), 0, Math.sin(y));
        double speed = v.length();
        double cruise = p.cruiseSpeed();
        if (drive < 0) {
            double flare = Math.clamp((v.horizontalDistance() - .15) * .32, 0, .26);
            return arrest(approach(v, new Vec3(0, flare, 0), p.braking()), height);
        }
        if (drive == 0 && (keys.ascend() || keys.descend() || sideways != 0 || speed < .26
                || v.horizontalDistance() < .15 && speed < cruise)) {
            double vertical = keys.ascend() ? p.climbSpeed() : keys.descend() ? -p.descendSpeed() : 0;
            Vec3 hover = left.scale(sideways * a.strafe() * cruise).add(0, vertical, 0);
            return arrest(approach(v, hover, p.braking() * .76), height);
        }

        // No throttle: trade a shallow descent for a long glide. With throttle the shoulder sets
        // the climb and the hand sets the side slip. Limit curvature in both axes during a dive.
        boolean gliding = drive == 0;
        double wanted = gliding ? 4.5 : pitch;
        if (keys.ascend()) wanted = Math.min(wanted - 24, -32);
        else if (keys.descend()) wanted = Math.max(wanted + 32, 46);
        double target = Math.toRadians(Math.clamp(wanted, -80, 82));
        double angle = Math.atan2(-v.y, v.horizontalDistance());
        double authority = Math.clamp(cruise / Math.max(.01, speed), a.fastTurn(), 1);
        double limit = Math.toRadians(12 * authority);
        // Opening the wings against a steep dive produces more lift than rolling into it.
        double lift = 1 + .64 * Math.max(0, Math.sin(angle));
        angle += Math.clamp(target - angle, -limit * lift, limit);
        double slip = Math.atan2(v.dot(left), v.dot(ahead));
        double request = sideways * Math.atan(a.strafe());
        double bend = Math.clamp(request - slip, -limit, limit);
        Vec3 track = ahead.scale(Math.cos(slip + bend)).add(left.scale(Math.sin(slip + bend)));

        // Round out before terrain. Limit the slope, so the downwards speed goes back into
        // forward travel. Banking and lifting the nose both cost energy.
        double room = Math.max(0, height - 1.35);
        double descent = Math.min(1, Math.min(room * .26, Math.sqrt(.36 * room)) / Math.max(.1, speed));
        angle = Math.min(angle, Math.asin(descent));
        double slope = Math.sin(angle);
        double powered = cruise * (keys.boost() ? a.boost() : 1);
        double thrust = gliding ? 0 : Math.clamp((powered - speed) * .22, 0, p.acceleration());
        double work = a.gravity() * slope;
        double drag = a.drag() * (gliding ? .71 * speed : Math.max(0, speed - powered));
        double loss = speed * (.52 * bend * bend + .002 * Math.abs(sideways));
        double floor = gliding ? 0 : Math.min(speed + p.acceleration(), powered * (1 - .34 * Math.max(0, -slope)));
        double next = Math.clamp(speed + thrust + work - drag - loss, floor, a.maxSpeed());
        return track.scale(next * Math.cos(angle)).add(0, -next * slope, 0);
    }

    /** Integrate a sideways dodge and a rising then falling arc. The first and last tangents are level. */
    static Vec3 roll(AerialMount p, Vec3 entry, float yaw, int side, int tick, double height) {
        double u = (tick + .5) / p.agility().rollTicks();
        double arc = Math.sin(Math.PI * u);
        double y = Math.toRadians(yaw);
        double lateral = side * p.agility().rollSpeed() * arc * arc;
        double along = Math.max(p.cruiseSpeed() * .55, entry.horizontalDistance());
        double lift = .33 * Math.sin(2 * Math.PI * u);
        Vec3 v = new Vec3(lateral * Math.cos(y) - along * Math.sin(y),
                Math.max(-height * .25, lift + entry.y * (1 - arc)),
                lateral * Math.sin(y) + along * Math.cos(y));
        return v.length() > p.agility().maxSpeed() ? v.normalize().scale(p.agility().maxSpeed()) : v;
    }

    /** Even if the throttle is released at terminal speed, leave time to extend the feet. */
    private static Vec3 arrest(Vec3 v, double height) {
        return v.y < -.21 * height ? new Vec3(v.x, -.21 * height, v.z) : v;
    }

    private static Vec3 approach(Vec3 v, Vec3 goal, double delta) {
        Vec3 change = goal.subtract(v);
        return change.length() <= delta ? goal : v.add(change.normalize().scale(delta));
    }
}
