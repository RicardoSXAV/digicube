package com.digicube.entity.ai;

import com.digicube.entity.DigimonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.phys.Vec3;

/**
 * Steering uses the flight navigation's collision-aware waypoints, with gradual turns and arrival braking. A point to
 * face ({@link #face}) turns the body to it instead of the way it flies, and lets it fly any way at full speed (a fighter
 * sidling round its prey).
 */
public final class DigimonFlightMoveControl extends MoveControl<DigimonEntity> {
    private Vec3 facing;
    private Vec3 breakLine = Vec3.ZERO;
    private int breakUntil, dodgeAgain;

    /** Cross a shot's line once it leaves. Preserve the lift and never interrupt a diving beat. */
    private Vec3 combatStep(Vec3 velocity) {
        if (!(mob.getTarget() instanceof DigimonEntity foe) || mob.usingWingWave()) return velocity;
        var move = foe.getActiveAttack();
        if (mob.tickCount >= dodgeAgain && move != null && move.isRanged() && foe.strikeTarget() == mob
                && foe.currentAttackTick() >= move.hitTick() && foe.currentAttackTick() <= move.hitTick() + 2) {
            dodgeAgain = mob.tickCount + 8;
            if (foe.currentAttackTick() < mob.tactics().reactionTicks()
                    || mob.getRandom().nextFloat() >= DigimonAttackGoal.dodgeChance(mob, mob.tactics())) return velocity;
            Vec3 line = foe.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
            double sign = mob.getRandom().nextBoolean() ? 1 : -1;
            for (int i = 0; i < 2; i++, sign = -sign) {
                Vec3 step = new Vec3(-line.z * sign, 0, line.x * sign).scale(.67).add(line.scale(.27));
                var path = mob.getBoundingBox().expandTowards(step.scale(6));
                if (!mob.level().getWorldBorder().isWithinBounds(path) || !mob.level().noCollision(mob, path)) continue;
                breakLine = step;
                breakUntil = mob.tickCount + 6;
                dodgeAgain = mob.tickCount + 52;
                mob.countDodge();
                break;
            }
        }
        if (mob.tickCount >= breakUntil) return velocity;
        float yaw = (float) Math.toDegrees(Math.atan2(mob.getX() - foe.getX(), foe.getZ() - mob.getZ()));
        mob.setYRot(rotlerp(mob.getYRot(), yaw, 16));
        mob.yBodyRot = mob.yHeadRot = mob.getYRot();
        return breakLine.add(0, velocity.y, 0);
    }

    public DigimonFlightMoveControl(DigimonEntity mob) { super(mob); }

    /** For this tick: face {@code point} rather than the way it flies. */
    public void face(Vec3 point) { facing = point; }

    @Override public void tick() {
        mob.setSpeed(0);
        mob.setXxa(0);
        mob.setYya(0);
        mob.setZza(0);
        if (!mob.isFlyingMovement()) {
            // Keep both feet planted during the push-off and touchdown. A ground pivot would start a
            // second turn and break off after just a few degrees when the wings take over.
            if (mob.stepsRound() && mob.aerialMount() == null && mob.getFlightPhase() != FlightPhase.GROUNDED)
                mob.steered();
            facing = null;
            return;
        }
        var mount = mob.aerialMount();
        boolean feathered = mount != null && mount.feathered();
        // A walking flyer already turned onto the waypoint. A second pivot by the ground controller
        // doubles the turn rate. Let the neck catch up independently through takeoff and approach.
        boolean cruising = mob.stepsRound() && !feathered && facing == null && !mob.flightFighting();
        if (feathered || cruising) mob.steered();
        boolean quick = mob.getLocomotion().flight().timing().quickLanding();
        boolean descending = quick && mob.getFlightPhase() == FlightPhase.APPROACH;
        Vec3 desired = Vec3.ZERO;
        if (operation == Operation.MOVE_TO) {
            Vec3 offset = new Vec3(wantedX, wantedY, wantedZ).subtract(mob.position());
            double distance = offset.length();
            if (distance > .02) {
                float yaw = (float) (Math.toDegrees(Math.atan2(offset.z, offset.x)) - 90);
                if (facing == null && offset.horizontalDistanceSqr() > .01) {
                    if (cruising) {
                        if (offset.horizontalDistanceSqr() > .25 && (mob.getDeltaMovement().horizontalDistanceSqr() > .001
                                || Math.abs(Mth.wrapDegrees(yaw - mob.getYRot())) >= 15))
                            mob.setYRot(rotlerp(mob.getYRot(), yaw, Math.min(8, mob.steadyTurnRate())));
                    } else if (!feathered) mob.setYRot(rotlerp(mob.getYRot(), yaw, 8));
                    else if (mob.getFlightPhase() != FlightPhase.TAKEOFF && offset.horizontalDistanceSqr() > .25)
                        mob.setYRot(FeatherFlight.heading(mount, mob.getYRot(), yaw, mob.getDeltaMovement().length()));
                }
                mob.yBodyRot = mob.getYRot();
                if (!cruising) mob.yHeadRot = mob.getYRot();
                double turn = facing != null ? 1 : Mth.clamp(1 - Math.abs(Mth.wrapDegrees(yaw - mob.getYRot())) / 150, .2, 1);
                double speed = mob.getLocomotion().flight().speed() * Math.clamp(speedModifier, 0, 1);
                desired = offset.scale(Math.min(speed * turn, distance * .3) / distance);
                // Turning around on the horizontal plane must not choke a vertical descent.
                if (descending && offset.y < 0) {
                    desired = new Vec3(desired.x, Math.max(-speed * .84, offset.y * .47), desired.z);
                }
            }
        }
        if (facing != null) {
            Vec3 to = facing.subtract(mob.position());
            if (to.horizontalDistanceSqr() > .01) mob.setYRot(rotlerp(mob.getYRot(), (float) (Math.toDegrees(Math.atan2(to.z, to.x)) - 90), 12));
            mob.yBodyRot = mob.yHeadRot = mob.getYRot();
            facing = null;
        }
        operation = Operation.WAIT;
        Vec3 velocity;
        if (feathered) {
            velocity = mob.getFlightPhase() == FlightPhase.TAKEOFF
                    ? FeatherFlight.launch(mount, mob.getDeltaMovement(), mob.getFlightPhaseTime(0), Vec3.ZERO)
                    : FeatherFlight.follow(mount, mob.getDeltaMovement(), desired);
        } else velocity = mob.getDeltaMovement().lerp(desired, descending ? .52 : quick ? .33 : .24);
        if (feathered && mob.getLocomotion().flight().sortie() != null) velocity = combatStep(velocity);
        if (mob.flightReserve().exhausted()) {
            // Fuel exhaustion permits a controlled descent, never an unlimited hover.
            velocity = new Vec3(velocity.x * .94, Math.min(velocity.y, -.12), velocity.z * .94);
        }
        mob.setDeltaMovement(velocity);
        mob.setXRot(0);
    }
}
