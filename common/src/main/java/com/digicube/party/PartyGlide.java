package com.digicube.party;

import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.platform.Services;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A catch uses the actual party member. Only reaching the raised hand arrests the fall. */
public final class PartyGlide {
    private PartyGlide() {}

    public static final double DESCENT = .145;
    public static final float PLAYER_SCALE = .9375F;
    private static final double MIN_DROP = 3.25;
    private static final double MAX_REACH = 18;

    public record Catch(int entity, long start, Vec3 origin, float heading, int approach, boolean left) {
        public float age(Player player, float partial) {
            return Math.max(0, player.level().getGameTime() - start + partial);
        }

        public int side() { return left ? 1 : -1; }

        public float facing(Vec3 hand, float yaw, float age) {
            Vec3 delta = hand.subtract(origin);
            float bearing = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
            float launch = Mth.rotLerp((float) smooth(Math.min(1, age / 2)), heading, bearing);
            return Mth.rotLerp((float) smooth(Math.min(1, age / approach)), launch, yaw);
        }

        /** Move out over the ledge first, then dive to the moving hand. Both endpoints have zero relative speed. */
        public Vec3 point(Vec3 hand, float age) {
            if (age >= approach) return hand;
            double u = Math.clamp(age / approach, 0, 1);
            double horizontal = pursuit(u);
            double vertical = smooth(u * (.45 + .55 * u));
            double arch = 16 * u * u * (1 - u) * (1 - u);
            return new Vec3(origin.x + horizontal * (hand.x - origin.x),
                    origin.y + vertical * (hand.y - origin.y) + arch,
                    origin.z + horizontal * (hand.z - origin.z));
        }
    }

    // A short acceleration, cruise and flare keep distant moving targets within the flight step limit.
    private static double pursuit(double u) {
        double ramp = .13, end = .79;
        double t = Math.min(u, end);
        if (t < ramp) return t * t / (2 * ramp * (end - ramp));
        if (t > end - ramp) return 1 - (end - t) * (end - t) / (2 * ramp * (end - ramp));
        return (t - ramp / 2) / (end - ramp);
    }

    private static double smooth(double u) { return u * u * (3 - 2 * u); }

    /** Shared by the physical flight, player arm and bird. Distances are in avatar pixels. */
    public record Suspension(float shoulder, float tilt, float trail, float stride) {
        public Vec3 wrist(Vec3 feet, float yaw, float scale, int side) {
            double unit = scale * PLAYER_SCALE / 16;
            return feet.add(new Vec3(side * 5.75, 24.016 - shoulder + 10 * Math.cos(tilt), 10 * Math.sin(tilt))
                    .scale(unit).yRot((float) Math.toRadians(-yaw)));
        }
    }

    public static Suspension suspension(float tick) {
        double slow = tick * Math.PI / 14;
        double beat = 4 * slow + .46 * Math.sin(slow - .2) + .15 * Math.sin(2 * slow + .7);
        beat += .21 * Math.sin(beat - .6);
        // Take up the load once. The feet anchor the wrist while the wings work above it.
        double drop = .27 + 1.05 * Math.exp(-.4 * tick);
        return new Suspension((float) drop, (float) Math.toRadians(23),
                (float) (.27 + .06 * Math.sin(beat - 1.94)), (float) (.085 + .08 * Math.sin(slow - .3)));
    }

    public static boolean falling(Player player, boolean jump, double vertical) {
        return jump && vertical < 0 && player.isAlive() && !player.isSpectator() && !player.onGround()
                && !player.getAbilities().flying && !player.isFallFlying() && !player.isPassenger()
                && !player.isSwimming() && !player.isInLiquid() && !player.onClimbable() && !player.isSleeping()
                && !player.hasEffect(MobEffects.SLOW_FALLING) && !player.hasEffect(MobEffects.LEVITATION);
    }

    /** Enough open air for a meaningful catch, including the time to fly there at the current fall speed. */
    private static boolean clearDrop(ServerPlayer player, double speed, int ticks) {
        double drop = 0;
        for (int i = 0; i < ticks; i++) {
            speed = (speed - player.getGravity()) * .98;
            drop -= speed;
        }
        var box = player.getBoundingBox();
        var below = box.setMaxY(box.minY).setMinY(box.minY - Math.max(MIN_DROP, drop + .25)).deflate(.015, 0, .015);
        return !player.level().getBlockCollisions(player, below).iterator().hasNext()
                && !player.level().containsAnyLiquid(below);
    }

    private static boolean available(DigimonEntity bird, ServerPlayer player) {
        return bird.isAlive() && bird.level() == player.level() && bird.isOwnedBy(player)
                && !bird.isPassenger() && !bird.isVehicle() && !bird.isLeashed() && !bird.isNoAi()
                && !bird.evolutionLocked() && !bird.isInLiquid() && !bird.isAttacking();
    }

    // Captures are periodic. Growth or reversion may already have changed the live form this tick.
    static boolean canGlide(PartyMember member, DigimonEntity live) {
        return live != null ? live.getLocomotion().partyGlide()
                : DigimonSpeciesRegistry.get(member.species()).map(s -> s.locomotion().partyGlide()).orElse(false);
    }

    private static DigimonEntity helper(PartySavedData data, ServerPlayer player, Catch grip) {
        for (PartyMember member : data.roster().party(player.getUUID())) {
            if (member.defeated() || member.egg()) continue;
            var live = PartyManager.live(data, member);
            if (!canGlide(member, live)) continue;
            if (grip == null && live == null) live = PartyManager.launchHelper(data, member, player);
            if (live != null && (grip == null ? live.distanceToSqr(player) <= MAX_REACH * MAX_REACH
                    : live.getId() == grip.entity()) && available(live, player)) return live;
        }
        return null;
    }

    /** A client tick with no movement packet clears known movement, even in a continuous fall. */
    private static double descent(ServerPlayer player, PartySavedData.Session session, long now, boolean incoming) {
        double speed = player.getKnownMovement().y;
        if (speed == 0 && session.glideSampleTick == now - 1) {
            double observed = player.getY() - session.glideSampleY;
            if (Math.abs(observed) < 4) speed = observed;
        }
        session.glideSampleTick = now;
        session.glideSampleY = player.getY();
        if (player.onGround() || speed > 0) {
            session.lastDescentTick = Long.MIN_VALUE;
            session.retryGlideAt = 0;
        } else if (speed < 0) {
            session.lastDescentTick = now;
        } else if (incoming && session.lastDescentTick >= now - 2) {
            // Bridge a short gap only for an existing rescue. Key release and contact still win immediately.
            return -DESCENT;
        }
        return speed;
    }

    /** Check the first part of the descent too. A wrist above the lip can be clear at the instant of contact. */
    private static boolean openSide(ServerPlayer player, DigimonEntity bird, int side) {
        var flight = bird.getLocomotion().flight();
        var hand = suspension(0).wrist(player.position(), player.yBodyRot, player.getScale(), side);
        double half = Math.max(bird.getBbWidth(), flight.clearanceWidth()) * .5;
        var path = new AABB(hand.x - half, player.getY() - 1, hand.z - half, hand.x + half,
                hand.y + flight.clearanceHeight(), hand.z + half);
        return !player.level().getBlockCollisions(bird, path).iterator().hasNext();
    }

    public static void tick(PartySavedData data, ServerPlayer player, boolean deviceAway) {
        Catch grip = Services.PLATFORM.glide(player);
        long now = player.level().getGameTime();
        var session = data.session(player.getUUID());
        double velocity = descent(player, session, now, grip != null);
        boolean falling = !deviceAway && falling(player, player.getLastClientInput().jump(), velocity);
        if (grip == null && (!falling || now < session.retryGlideAt
                || velocity > -.07 || !clearDrop(player, velocity, 4))) return;
        DigimonEntity bird = falling ? helper(data, player, grip) : null;
        if (bird == null) {
            if (grip != null) release(player, grip);
            return;
        }
        if (grip == null) {
            boolean left = player.getMainArm() == HumanoidArm.RIGHT;
            if (!openSide(player, bird, left ? 1 : -1) && openSide(player, bird, left ? -1 : 1))
                left = !left;
            Vec3 target = suspension(0).wrist(player.position(), player.yBodyRot, player.getScale(), left ? 1 : -1);
            double distance = target.distanceTo(bird.position());
            int duration = Math.clamp(3 + (int) Math.ceil(distance / 2), 4, 13);
            // Shorten the last few wing beats for a late press, keeping a visible collision-tested flight.
            int fastest = Math.max(4, (int) Math.ceil(distance * .67));
            while (duration > fastest && !clearDrop(player, velocity, duration)) duration--;
            if (duration > 4 && !clearDrop(player, velocity, duration)) return;
            grip = new Catch(bird.getId(), now, bird.position(), bird.yBodyRot, duration, left);
            Services.PLATFORM.setGlide(player, grip);
            bird.getNavigation().stop();
        }
        float age = grip.age(player, 0);
        float load = Math.max(0, age - grip.approach());
        Vec3 hand = suspension(load).wrist(player.position(), player.yBodyRot, player.getScale(), grip.side());
        Vec3 point = grip.point(hand, age);
        // Unfolding the wings refreshes dimensions and can move the feet. Measure from the refreshed box.
        bird.setFlightPhase(FlightPhase.FLYING);
        Vec3 step = point.subtract(bird.position());
        var level = player.level();
        var box = bird.getBoundingBox().move(step);
        // A wall, a blocked hand or a warp breaks the intercept. Never pull through solid terrain.
        if (step.lengthSqr() > 9 || !level.getWorldBorder().isWithinBounds(box)
                || !level.noCollision(bird, box) || level.containsAnyLiquid(box)) {
            session.retryGlideAt = now + 3;
            release(player, grip);
            return;
        }
        bird.setDeltaMovement(Vec3.ZERO);
        bird.move(MoverType.SELF, step);
        bird.resetFallDistance();
        if (bird.distanceToSqr(point) > .0025) {
            session.retryGlideAt = now + 3;
            release(player, grip);
            return;
        }
        float yaw = grip.facing(hand, player.yBodyRot, age);
        bird.setYRot(yaw);
        bird.setYBodyRot(yaw);
        bird.setYHeadRot(yaw);
        if (age >= grip.approach()) brake(player);
    }

    private static void release(ServerPlayer player, Catch grip) {
        Services.PLATFORM.setGlide(player, null);
        if (player.level().getEntity(grip.entity()) instanceof DigimonEntity bird && bird.isOwnedBy(player)
                && bird.isAlive() && bird.getFlightPhase() == FlightPhase.FLYING) {
            bird.setFlightPhase(FlightPhase.APPROACH);
            bird.requestFlightLanding();
        }
    }

    public static void brake(Player player) {
        var v = player.getDeltaMovement();
        if (v.y < -DESCENT) player.setDeltaMovement(v.x, -DESCENT, v.z);
        player.resetFallDistance();
    }
}
