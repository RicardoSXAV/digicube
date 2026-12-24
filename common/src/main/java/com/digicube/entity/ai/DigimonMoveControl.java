package com.digicube.entity.ai;

import com.digicube.entity.DigimonEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.control.MoveControl;

/**
 * Vanilla ground control plus gradual three-dimensional steering for aquatic species, and for a body that steps round on
 * its paws a turn onto its path at its own pace ({@link #steerSteadily}).
 */
public final class DigimonMoveControl extends MoveControl<DigimonEntity> {
    /** Water momentum retained each tick; acceleration reaches the data-defined cruise speed. */
    public static final double WATER_DRAG = 0.9;

    /**
     * Bind the controller after species data selects aquatic movement.
     * @param mob the shared Digimon entity
     */
    public DigimonMoveControl(DigimonEntity mob) {
        super(mob);
    }

    /** This tick's facing walk (see {@link #walkFacing}); consumed by the next {@link #tick}. */
    private boolean facing;
    private float facingYaw;
    private double facingX, facingZ, facingSpeed;

    /**
     * Walk along ({@code forward}, {@code left}), a direction in the frame of {@code yaw}, facing {@code yaw}: backing
     * off its tamer, say ({@code -1, 0}). See {@link #walkToward}.
     */
    public void walkFacing(float yaw, double forward, double left, double speed) {
        double r = yaw * Mth.DEG_TO_RAD;
        walkToward(yaw, -Math.sin(r) * forward + Math.cos(r) * left, Math.cos(r) * forward + Math.sin(r) * left, speed);
    }

    /**
     * Walk along the world direction ({@code dx}, {@code dz}) (none: stand) while facing {@code yaw}: a fighter circling
     * its enemy, a thrower side-stepping to its catch, watching its enemy. Valid for one tick; the directional gait plays
     * the steps, and the pace matches an ordinary move at {@code speed}. The body faces {@code yaw} only as an animal
     * would ({@link #facingFor}): a long way aside or back it turns to walk where it goes instead.
     */
    public void walkToward(float yaw, double dx, double dz, double speed) {
        facing = true; facingYaw = yaw; facingX = dx; facingZ = dz; facingSpeed = speed;
        operation = Operation.WAIT;
    }

    /**
     * Degrees off its face within which a facing walk counts as ahead, and past which (off its tail) as backing; between,
     * it is a step aside. A body that turns to its way keeps its face within AHEAD of it, so the gait plays the walk alone.
     */
    private static final float AHEAD = 30, BEHIND = 150;
    /** Ticks a body that turned to its way keeps that facing when it stops, and ticks of rest that give it a fresh step aside. */
    private static final int HOLD = 8, REST = 10;
    /** What this run of facing walks has gone aside and back, blocks, and whether it has turned to walk its way. */
    private double asideRun, backRun, lastX, lastZ;
    private boolean ownWay;
    private int lastFacingTick = Integer.MIN_VALUE / 2, stoodFor;

    /** Blocks a body steps aside (a step or two of its own) before it turns to walk its way. */
    private double asideMost() { return .4 + .5 * mob.getBbWidth(); }

    /** Blocks a body backs off facing something before it turns to walk away. */
    private double backMost() { return 1.2 + .8 * mob.getBbWidth(); }

    /**
     * Where a facing walk's body faces this tick: {@code face}, as asked, while it walks that way or steps aside or back
     * for a step or two (a dodge, a shuffle into place, a step back off a foe or its tamer). Going on aside or back it
     * turns to walk where it goes, its face kept as near {@code face} as {@link #AHEAD} allows (its head can look the rest
     * of the way), as a dog circles what it watches: no animal walks sideways for long, and a crab's sidestep played for
     * seconds was the commonest fault of a body moved by a goal that keeps its face on something. Once it stops it holds
     * its facing a beat, then turns back to {@code face}; a run of these walks ends after {@link #REST} ticks without one.
     * A body made to walk side-on ({@code locomotion.travel_facing}, a crab) always faces as asked.
     */
    private float facingFor(float face, double dx, double dz) {
        if (mob.getLocomotion().travelFacing() != null) return face;
        int now = mob.tickCount;
        boolean fresh = now - lastFacingTick > 1;
        if (now - lastFacingTick > REST) { asideRun = backRun = 0; ownWay = false; stoodFor = 0; }
        lastFacingTick = now;
        double mx = fresh ? 0 : mob.getX() - lastX, mz = fresh ? 0 : mob.getZ() - lastZ;
        lastX = mob.getX(); lastZ = mob.getZ();
        if (dx * dx + dz * dz < 1.0E-6) {
            // standing: a beat in the facing it walked with, then back to its face; a rest gives it a fresh step aside
            if (++stoodFor >= REST) { asideRun = backRun = 0; }
            if (ownWay && stoodFor < HOLD) return mob.getYRot();
            ownWay = false;
            return face;
        }
        stoodFor = 0;
        float way = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
        float off = Math.abs(Mth.wrapDegrees(way - face));
        if (off <= AHEAD) { asideRun = backRun = 0; ownWay = false; return face; }
        if (!ownWay) {
            // what the last tick covered, in the frame of the body as it was drawn
            double r = mob.yBodyRot * Mth.DEG_TO_RAD, ahead = -Math.sin(r) * mx + Math.cos(r) * mz, aside = Math.cos(r) * mx + Math.sin(r) * mz;
            asideRun += Math.abs(aside);
            backRun += Math.max(0, -ahead);
            ownWay = asideRun > asideMost() || backRun > backMost() || off < BEHIND && backRun > 0 && asideRun + backRun > asideMost();
        }
        return ownWay ? way + Mth.clamp(Mth.wrapDegrees(face - way), -AHEAD, AHEAD) : face;
    }

    /** Whether this body last turned a facing walk to walk its own way (development traces). */
    public boolean walksOwnWay() { return ownWay; }

    /**
     * Ticks a steady body takes to gather its pace setting off (vanilla's was there in two), the share of it it starts
     * with, and the ticks without a path after which it counts as setting off again.
     */
    private static final float START_TICKS = 6, START_KEEP = .3F;
    private static final int RESTART_AFTER = 3;
    /** Ticks on a path since it set off, and ticks without one. */
    private int walking, standing;

    /** A body coming round to its path keeps its whole pace within SLOW_FROM degrees of it and none past SLOW_TO. */
    private static final float SLOW_FROM = 30, SLOW_TO = 90;
    /** Share of its pace a serpent keeps however far round it has to come. */
    private static final float SLITHER = .25F;
    /** Degrees a tick a swimmer turns at most, and the share of its pace it glides on while it comes round past SLOW_TO. */
    public static final float SWIM_TURN = 7, GLIDE = .1F;
    /** Share of the pace whose turn just meets a node that a swimmer keeps: it carries some speed on into the turn. */
    private static final float MEET = .7F;
    /**
     * Degrees a tick a swimmer pitches at most, how steeply it swims up or down, and the blocks off to the side from
     * which it steers toward a node (nearer, it swims straight up or down to it).
     */
    private static final float PITCH_TURN = 4, SWIM_PITCH = 80, STEER_FROM = .75F;
    /** Blocks aside a node up on a bank (out of the water) has to be for a swimmer to turn to face it. */
    private static final float BANK_ASIDE = .25F;

    /**
     * A body that steps round on its paws ({@link DigimonEntity#steadyTurnRate}) comes round to its path from where its
     * body faces no faster than its pivot plants them, gathering into the turn and braking out of it (vanilla turned it up
     * to 90 degrees a tick); a hurried one (a navigation pace over 1) up to {@link SteadyBodyControl#BRISK} times as fast.
     * Well off its path it slows, and from SLOW_TO off it steps round on the spot before it sets off, as an animal does.
     */
    private void steerSteadily() {
        double dx = wantedX - mob.getX(), dz = wantedZ - mob.getZ();
        if (dx * dx + dz * dz < 1.0E-6) return;
        float from = mob.yBodyRot, off = Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90 - from);
        float step = SteadyBodyControl.ease(mob.bodyTurn(), off, mob.steadyTurnRate() * (float) Mth.clamp(speedModifier, 1, SteadyBodyControl.BRISK));
        mob.setYRot(from + step);
        mob.steered();
        float left = Math.abs(off - step);
        // A serpent turns on the spot no further than its neck lets its head (DigimonEntity.holdNeck): it slithers on
        // through the turn, slowly, its body curling after its head; a node close beside it counts as reached from further
        // off (DigimonAmphibiousNavigation), so it never circles one inside its turn.
        float keep = mob.serpent() != null ? SLITHER : 0;
        // setting off it gathers its pace over a few strides, as its stride grows (the gait's amplitude eases in as well);
        // a chase sets off at once
        float start = mob.getTarget() != null ? 1 : START_KEEP + (1 - START_KEEP) * (float) Mth.smoothstep(Math.min(1, walking / START_TICKS));
        mob.setZza(mob.zza * start * Math.max(keep, (float) Mth.smoothstep(Mth.clamp((SLOW_TO - left) / (SLOW_TO - SLOW_FROM), 0, 1))));
    }

    /** The heading of the path being walked, kept through a jump (vanilla's JUMPING has no wanted position). */
    private float travelYaw;

    /**
     * A body with {@code locomotion.travel_facing} (Crabmon) keeps walking its path but looks elsewhere: at its enemy
     * close by, side-on when it hurries, otherwise along its travel, turning there at the facing's rate. Vanilla has
     * already put the whole input forward along the path; it is split here in the body's own frame, so the pace is the
     * same and the directional gait plays forward, backward or sideways steps.
     */
    private void faceWhileTravelling(Operation operation, float before) {
        var rule = mob.getLocomotion().travelFacing();
        if (rule == null || mob.zza == 0 && mob.xxa == 0) return;
        if (operation == Operation.MOVE_TO) {
            double dx = wantedX - mob.getX(), dz = wantedZ - mob.getZ();
            if (dx * dx + dz * dz > 1.0E-6) travelYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
            else return;
        }
        float want = travelYaw;
        net.minecraft.world.entity.LivingEntity enemy = mob.getTarget();
        if (enemy != null && enemy.isAlive() && mob.distanceToSqr(enemy) < rule.faceTargetWithin() * rule.faceTargetWithin()) {
            want = (float) (Mth.atan2(enemy.getZ() - mob.getZ(), enemy.getX() - mob.getX()) * Mth.RAD_TO_DEG) - 90;
        } else if (speedModifier >= rule.sideOnFrom()) {
            // Whichever flank is nearer leads, so a bend in the path never swings the body round.
            float a = travelYaw + 90, b = travelYaw - 90;
            want = Math.abs(Mth.wrapDegrees(a - before)) <= Math.abs(Mth.wrapDegrees(b - before)) ? a : b;
        }
        float yaw = rotlerp(before, want, rule.turnRate());
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
        float input = mob.zza;
        double off = (travelYaw - yaw) * Mth.DEG_TO_RAD;
        mob.setZza((float) (Math.cos(off) * input));
        mob.setXxa((float) (-Math.sin(off) * input));
    }

    @Override
    public void tick() {
        if (facing && !mob.combatControlsLocked() && (!mob.canSwim() || !mob.isInWater())) {
            facing = false;
            float face = facingFor(facingYaw, facingX, facingZ);
            // In a fight it comes round briskly (24 degrees a tick); out of one a body that steps round turns at its own
            // pace, eased, as it does on a path.
            if (mob.getTarget() == null && mob.steadyTurnRate() > 0) {
                mob.setYRot(mob.getYRot() + SteadyBodyControl.ease(mob.bodyTurn(), Mth.wrapDegrees(face - mob.getYRot()),
                        mob.steadyTurnRate() * SteadyBodyControl.BRISK));
            } else mob.setYRot(rotlerp(mob.getYRot(), face, 24));
            mob.yBodyRot = mob.getYRot();
            // the body keeps the facing given here (a fighter's body squares up to its enemy only standing on its own)
            mob.steered();
            float speed = (float) (facingSpeed * mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
            double length = Math.sqrt(facingX * facingX + facingZ * facingZ);
            mob.setSpeed(speed);
            if (length < 1.0E-3) { mob.setZza(0); mob.setXxa(0); return; }
            // the world direction in the frame the body has now; turned to its way, it comes round before it walks on,
            // keeping its whole pace within SLOW_FROM of its way and none past SLOW_TO, as on a path
            double r = mob.getYRot() * Mth.DEG_TO_RAD;
            double forward = (-Math.sin(r) * facingX + Math.cos(r) * facingZ) / length, left = (Math.cos(r) * facingX + Math.sin(r) * facingZ) / length;
            float keep = 1;
            if (ownWay) {
                float off = (float) Math.toDegrees(Math.acos(Mth.clamp(forward, -1, 1)));
                keep = (float) Mth.smoothstep(Mth.clamp((SLOW_TO - off) / (SLOW_TO - SLOW_FROM), 0, 1));
            }
            // Mob input carries the speed (as vanilla's MOVE_TO does); travel applies it once more.
            mob.setZza((float) (forward * speed * keep));
            mob.setXxa((float) (left * speed * keep));
            return;
        }
        facing = false;
        // Mob runs controls after customServerAiStep. Stopping navigation alone
        // leaves MOVE_TO/JUMPING queued and can overwrite the cast's heading.
        if (mob.combatControlsLocked()) {
            operation = Operation.WAIT;
            mob.setSpeed(0);
            mob.setXxa(0);
            mob.setYya(0);
            mob.setZza(0);
            return;
        }
        if (!mob.canSwim() || !mob.isInWater()) {
            Operation groundOperation = operation;
            float facingBefore = mob.getYRot();
            // Vanilla's moves set only the forward input, and its living tick only lets the input die away (2 % a tick): a
            // sideways share a facing walk left would drift the body on aside, blocks of it, turning onto a path or standing.
            mob.setXxa(0);
            super.tick();
            if (mob.canSwim()) {
                // Mob.setSpeed also sets forward input to that speed. Ground
                // travel multiplies input by speed again, making a deliberately
                // slow species effectively stationary. Keep vanilla path turns
                // and jumping, but apply the configured speed only once.
                if ((groundOperation == Operation.MOVE_TO || groundOperation == Operation.JUMPING)
                        && mob.zza > 0) {
                    mob.setZza(1);
                }
                mob.setYya(0);
                mob.setXRot(Mth.approachDegrees(mob.getXRot(), 0, 4));
            }
            if (groundOperation == Operation.MOVE_TO) { standing = 0; walking++; }
            else if (++standing >= RESTART_AFTER) walking = 0;
            if (groundOperation == Operation.MOVE_TO && mob.steadyTurnRate() > 0 && mob.getLocomotion().travelFacing() == null) steerSteadily();
            if (groundOperation == Operation.MOVE_TO || groundOperation == Operation.JUMPING) faceWhileTravelling(groundOperation, facingBefore);
            return;
        }
        mob.setXxa(0);
        if (operation != Operation.MOVE_TO || mob.getNavigation().isDone()) {
            mob.setSpeed(0);
            mob.setYya(0);
            mob.setZza(0);
            mob.setXRot(Mth.approachDegrees(mob.getXRot(), 0, 2));
            return;
        }
        double dx = wantedX - mob.getX();
        double dy = wantedY - mob.getY();
        double dz = wantedZ - mob.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal * horizontal + dy * dy < 0.0025) {
            mob.setSpeed(0);
            mob.setYya(0);
            mob.setZza(0);
            return;
        }
        // A swimmer gathers into a turn and eases out of it, and one well off its way all but stops to come round (a
        // serpent's body curls on the spot): carried on at speed it circled a node inside its turn for ever. A node
        // more above or below it than aside is swum up or down to on the heading it has: the way to a node overhead
        // means nothing, and chasing it spun the body round on the spot, or round and round down to it. A node up on a
        // bank it still turns to face, to press into the bank and climb out: swum up along the bank it waited under it.
        double distance = Math.sqrt(horizontal * horizontal + dy * dy);
        boolean bank = dy > 0 && horizontal > BANK_ASIDE
                && !mob.level().getFluidState(BlockPos.containing(wantedX, wantedY, wantedZ)).is(FluidTags.WATER);
        boolean steers = bank || horizontal > Math.max(STEER_FROM, Math.abs(dy));
        float yaw = steers ? (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90 : mob.getYRot();
        float pitch = Mth.clamp((float) (-Mth.atan2(dy, horizontal) * Mth.RAD_TO_DEG), -SWIM_PITCH, SWIM_PITCH);
        mob.setYRot(mob.getYRot() + SteadyBodyControl.ease(mob.bodyTurn(), Mth.wrapDegrees(yaw - mob.getYRot()), mob.swimTurnRate()));
        mob.setXRot(Mth.approachDegrees(mob.getXRot(), pitch, PITCH_TURN));
        mob.yBodyRot = mob.getYRot();
        mob.steered();
        // How far round (up, down or aside) the node still is from where it heads.
        var heading = net.minecraft.world.phys.Vec3.directionFromRotation(mob.getXRot(), mob.getYRot());
        float left = (float) Math.toDegrees(Math.acos(Mth.clamp((heading.x * dx + heading.y * dy + heading.z * dz) / distance, -1, 1)));
        float turn = (float) Mth.smoothstep(Mth.clamp((SLOW_TO - left) / (SLOW_TO - SLOW_FROM), 0, 1));
        // No faster than the circle its turn can draw through the node: a turn wider than that goes round it.
        double fits = Math.min(mob.swimTurnRate(), PITCH_TURN) * Mth.DEG_TO_RAD * distance / (2 * Math.max(1.0E-3, Math.sin(left * Mth.DEG_TO_RAD)));
        turn = Math.max(GLIDE, Math.min(turn, (float) (MEET * fits / Math.max(1.0E-3, mob.getLocomotion().swimSpeed()))));
        float arrival = (float) Mth.clamp(Math.sqrt(horizontal * horizontal + dy * dy) / 1.2, 0.15, 1);
        // Inputs are unit directions. Applying the speed here exactly once avoids
        // the squared-speed effect of multiplying both acceleration and inputs.
        mob.setSpeed((float) (mob.getLocomotion().swimSpeed() * (1 - WATER_DRAG)
                * Mth.clamp(speedModifier, 0, 1) * turn * arrival));
        mob.setZza(Mth.cos(mob.getXRot() * Mth.DEG_TO_RAD));
        mob.setYya(-Mth.sin(mob.getXRot() * Mth.DEG_TO_RAD));
        if (mob.horizontalCollision && dy > 0
                && !mob.level().getFluidState(BlockPos.containing(wantedX, wantedY, wantedZ)).is(FluidTags.WATER)) {
            mob.getJumpControl().jump();
        }
    }
}
