package com.digicube.entity.ai;

import com.digicube.digimon.AerialMount;
import com.digicube.entity.DigimonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.Vec3;

/**
 * Flies a body that never lands ({@code locomotion.flight.aloft}) along the paths its goals ask for, as its rider's
 * keys would: the same soaring handling ({@link AerialHandling#soar}), with the way to its path's next open point for
 * the rider's view and the pace the goal asks for as the throttle. So it sets off by tipping into its way, turns in arcs
 * it rolls into, and arrives slowing down into a hover. Over the last blocks, and whenever it has nowhere to go, it is a
 * hoverer: it eases onto the place itself and holds its height over the ground ({@code cruise_height} on its own,
 * the sheet's {@code low} beside its tamer).
 */
public final class AloftMoveControl extends MoveControl<DigimonEntity> {
    private final double[] turn = new double[1];
    private Vec3 facing;
    /** Blocks from its place within which it hovers onto it, and holds it. */
    private static final double SETTLE = 2.2, HOLD = .3;
    /** Share of its braking it counts on to stop at its place, and of a hover's wish it takes up a tick. */
    private static final double BRAKE_SHARE = .45, EASE = .18;
    /** Blocks a tick at which the body points along its way rather than holding its heading. */
    private static final double HEADING_PACE = .09;
    /** How much steeper than level (rise over run) its way must be for it to be flown as a hoverer rises and sinks. */
    private static final double STEEP = 1.4;
    /** Share of its low hover it keeps over the ground it travels across, and the ticks ahead (four times over) it looks for that ground. */
    private static final double FLOOR = .8;
    private static final int AHEAD = 2;

    public AloftMoveControl(DigimonEntity mob) { super(mob); }

    /** For this tick: face {@code point} rather than the way it flies (only a hovering body can). */
    public void face(Vec3 point) { facing = point; }

    @Override public void tick() {
        // under a rider the body is theirs (AerialRiding)
        if (mob.getControllingPassenger() instanceof net.minecraft.world.entity.player.Player) { facing = null; operation = Operation.WAIT; turn[0] = 0; return; }
        mob.setSpeed(0);
        mob.setXxa(0);
        mob.setYya(0);
        mob.setZza(0);
        if (!mob.isFlyingMovement()) { facing = null; operation = Operation.WAIT; return; }
        AerialMount p = mob.aloftHandling();
        var flight = mob.getLocomotion().flight();
        double cruise = p.cruiseSpeed();
        Vec3 at = mob.position(), v = mob.getDeltaMovement();
        double speed = v.length();
        Vec3 to = null;
        double distance = 0;
        if (operation == Operation.MOVE_TO) {
            to = new Vec3(wantedX, wantedY, wantedZ);
            distance = to.distanceTo(at);
            if (mob.getNavigation() instanceof AloftNavigation paths && !paths.isDone()) {
                Vec3 aim = paths.aim();
                if (aim != null) { to = aim; distance = Math.max(paths.remaining(), to.distanceTo(at)); }
            }
        }
        operation = Operation.WAIT;
        Vec3 next;
        if (to != null && distance > HOLD) {
            Vec3 offset = to.subtract(at);
            double near = offset.length();
            double most = cruise * (mob.flightReserve().exhausted() ? 1 : p.agility().boost());
            double pace = Mth.clamp(mob.paceForModifier(speedModifier), cruise * .25, most);
            // no faster than it can stop from by the time it is there
            pace = Math.min(pace, Math.max(.05, Math.sqrt(2 * p.braking() * BRAKE_SHARE * distance)));
            // straight up or down it rises and sinks on its beat, as it does in a hover
            boolean steep = Math.abs(offset.y) > offset.horizontalDistance() * STEEP;
            if (steep) pace = Math.min(pace, offset.y > 0 ? p.climbSpeed() : p.descendSpeed());
            if (distance < SETTLE || steep || pace < cruise * .3 && speed < cruise * .4) {
                // a hoverer over the last blocks: straight onto the place, the pace falling with what is left
                Vec3 wish = near < 1.0E-4 ? Vec3.ZERO : offset.scale((steep ? pace : Math.min(pace, near * .25)) / near);
                next = slowed(p, v, speed, cruise).lerp(wish, EASE);
                turn[0] = 0;
            } else {
                // a point inside the circle it turns in at this pace is flown round for ever: it slows to turn onto it
                if (speed > 1.0E-3) {
                    double off = Math.acos(Mth.clamp(v.dot(offset) / (speed * near), -1, 1));
                    double rate = Math.toRadians(p.turnDegrees() * AerialHandling.TURN_SCALE);
                    if (off > .2) pace = Math.min(pace, Math.max(cruise * .3, rate * near / (2 * Math.sin(Math.min(off, Math.PI / 2)))));
                }
                next = AerialHandling.soar(p, v, offset.scale(1 / near), 1, 0, false, false, pace / cruise, turn);
                // faster than the pace it wants (its place coming up, a turn to tighten) it flares the rest off
                double going = next.length();
                if (going > pace + 1.0E-3) next = next.scale(Math.max(pace, going - p.braking()) / going);
                // over the ground its path crosses, and what it is about to cross (a wall's top, a rise), it keeps its
                // height: a path's points only clear what is under them
                double low = AloftNavigation.heightOver(mob, at);
                for (int ahead = AHEAD; ahead <= AHEAD * 4; ahead += AHEAD) {
                    Vec3 there = at.add(next.x * ahead, 0, next.z * ahead);
                    if (mob.level().noCollision(mob, mob.getBoundingBox().move(there.subtract(at)))) low = Math.min(low, AloftNavigation.heightOver(mob, there));
                }
                double floor = flight.aloft().low() * (mob.windFrame()!=null ? .56 : FLOOR);
                if (low < floor) next = new Vec3(next.x, Math.max(next.y, Math.min(p.climbSpeed(), (floor - low) * .25)), next.z);
            }
        } else {
            // nowhere to go: it holds its place and its height over the ground
            double low = AloftNavigation.heightOver(mob, at);
            double want = restingHeight(flight);
            double rise = low >= AloftNavigation.PROBE ? -p.descendSpeed() * .4 : Mth.clamp((want - low) * .1, -p.descendSpeed() * .4, p.climbSpeed() * .4);
            next = slowed(p, v, speed, cruise).lerp(new Vec3(0, rise, 0), EASE);
            turn[0] = 0;
        }
        // Bound the change of thrust when passing between following, steering and waiting.
        if (mob.windFrame()==null && mob.getSwimRoll(0)==0 && v.length()<=p.agility().maxSpeed()) {
            Vec3 change = next.subtract(v);
            double limit = Math.max(p.braking(),.118);
            if (change.lengthSqr()>limit*limit) next = v.add(change.normalize().scale(limit));
        }
        if (next.lengthSqr() < 1.0E-6) next = Vec3.ZERO;
        next = com.digicube.entity.WindCombat.flight(mob.windFrame(), next, mob.getYRot());
        mob.setDeltaMovement(next);
        double flat = next.horizontalDistance();
        float yaw = mob.getYRot();
        var wind = mob.windFrame();
        boolean aiming = facing!=null && wind!=null && (wind.pose().needle()>=0 && wind.pose().needle()<8
                || wind.recovery()>0) && wind.pose().draw()<0;
        if (flat > HEADING_PACE && !aiming) {
            float heading = (float) (Math.toDegrees(Math.atan2(next.z, next.x)) - 90);
            yaw = rotlerp(yaw, heading, (float) Mth.clamp(flat / cruise, .3, 1) * 14);
        } else if (facing != null) {
            Vec3 look = facing.subtract(at);
            if (look.horizontalDistanceSqr() > .01) yaw = rotlerp(yaw, (float) (Math.toDegrees(Math.atan2(look.z, look.x)) - 90), aiming ? 11 : 5);
        }
        facing = null;
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
        if (flat > HEADING_PACE) mob.yHeadRot = Mth.approachDegrees(mob.yHeadRot, yaw, 12);
        mob.setXRot(0);
    }

    /** The speed a hoverer starts from: what is over a hover's pace is braked off first, as a flare takes it. */
    private static Vec3 slowed(AerialMount p, Vec3 v, double speed, double cruise) {
        double most = cruise * .4;
        if (speed <= most) return v;
        return v.scale(Math.max(most, speed - p.braking()) / speed);
    }

    /** Blocks over the ground it rests at: its sheet's low hover beside its tamer (and while held), else its cruise height. */
    private double restingHeight(com.digicube.digimon.DigimonFlight flight) {
        if (mob.windFrame()!=null && mob.getTarget()!=null) return 1.37;
        LivingEntity owner = mob.getOwner();
        double near = mob.getLocomotion().followStartDistance() + 1;
        boolean beside = owner != null && owner.isAlive() && owner.level() == mob.level() && mob.distanceToSqr(owner) < near * near;
        return beside ? flight.aloft().low() : flight.cruiseHeight();
    }
}
