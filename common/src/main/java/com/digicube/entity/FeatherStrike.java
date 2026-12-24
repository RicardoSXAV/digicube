package com.digicube.entity;

import com.digicube.digimon.DigimonAttack;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

/** One committed beat. The server drives the diving body, including under a rider, until the upward stroke is spent. */
final class FeatherStrike {
    private final DigimonEntity bird;
    private final boolean air;
    private final WingStroke stroke;
    private final Vec3 entry, direction, destination;
    private int extra;
    private Vec3 mark;

    FeatherStrike(DigimonEntity bird, Vec3 aim, boolean wave) {
        this.bird = bird;
        air = bird.isFlyingMovement();
        mark = aim;
        var rider = bird.rider();
        entry = air && rider != null ? bird.aerialRiding().lastStep() : bird.getDeltaMovement();
        Vec3 to = aim.subtract(bird.position().add(0, 1.1, 0));
        Vec3 view = rider == null ? to.normalize() : rider.getLookAngle();
        if (wave && air && rider == null && to.horizontalDistanceSqr() < 16 && to.y < 0
                && bird.aerialRiding().wingClearance(2) <= 1.3) view = new Vec3(0, -1, 0);
        stroke = wave ? WingStroke.choose(air, entry, view, rider != null && bird.aerialRiding().input().descend())
                : WingStroke.FORWARD;
        // A nearby crosshair hit needs parallax correction from the saddle down to the breast.
        direction = rider != null && (to.lengthSqr() > 14 * 14 || to.dot(view) < .1) ? view : to.normalize();
        Vec3 flat = to.multiply(1, 0, 1);
        destination = bird.position().add(flat.normalize().scale(Math.min(flat.length(), 11)));
        bird.level().playSound(null, bird.getX(), bird.getY(), bird.getZ(), SoundEvents.BREEZE_JUMP,
                SoundSource.NEUTRAL, .54F, air ? .85F : 1.12F);
    }

    WingStroke stroke() { return stroke; }
    float pitch() { return (float) Math.toDegrees(Math.atan2(-direction.y, direction.horizontalDistance())); }

    /** Prefer a clump that the prey will still occupy when the heat arrives. Respect cover and the owner's fuse. */
    static boolean hasPayoff(DigimonEntity bird, LivingEntity prey, Vec3 forecast, boolean inReach) {
        Vec3 origin = bird.position().add(0, 1.1, 0);
        if (bird.isFlyingMovement()) origin = origin.add(bird.getDeltaMovement().scale(3.4));
        Vec3 aim = forecast.subtract(origin).normalize();
        var front = FireFeatherEntity.Front.along(aim.y > -.82 ? aim
                : bird.isFlyingMovement() ? new Vec3(0, -1, 0) : Vec3.ZERO);
        var box = prey.getBoundingBox();
        Vec3 lead = forecast.subtract(box.getCenter());
        if (lead.length() > 2) lead = lead.normalize().scale(2);
        var future = box.move(lead);
        for (var f : bird.level().getEntitiesOfClass(FireFeatherEntity.class, box.inflate(5))) {
            if (f.getOwner() != bird || f.phase() != FireFeatherEntity.Phase.PLANTED || f.age() > FireFeatherEntity.LIFE - 21) continue;
            Vec3 center = f.position().add(0, .35, 0);
            Vec3 offset = f.position().subtract(origin);
            if (inReach && (offset.lengthSqr() > 7.25 * 7.25 || !front.contains(offset)
                    || !FireFeatherEntity.clear(bird, origin, center))) continue;
            if (future.distanceToSqr(center) <= FireFeatherEntity.BLAST * FireFeatherEntity.BLAST
                    && FireFeatherEntity.clear(bird, center, forecast)) return true;
        }
        return false;
    }

    /** Hold only a boosted dive's folded frame, never the ordinary airborne downstroke. */
    boolean tick(ServerLevel level, DigimonAttack attack, int t, Vec3 aim) {
        boolean wave = attack.kind() == DigimonAttack.Kind.DIVING_WAVE;
        int until = attack.hitTick() - t;
        if (!wave && until >= (bird.rider() == null ? 3 : 0)) mark = aim;
        if (mark.subtract(bird.position()).horizontalDistanceSqr() > .01) {
            float yaw = AttackGeometry.yaw(bird.position(), mark);
            bird.rushFacing(Mth.approachDegrees(bird.getYRot(), yaw, 21));
        }
        bird.getNavigation().stop();
        if (!wave) {
            if (until == 0) FireFeatherEntity.cast(level, bird, attack, mark);
            return true;
        }
        bird.resetFallDistance();
        if (stroke == WingStroke.DIVE && until > 0) return plunge(level, t, until);

        if (until > 0) {
            // Keep some carry through the wind-up. A forward stroke must not pull the rider to the floor.
            if (air) {
                double carry = Math.pow(.79, t + 1);
                bird.setDeltaMovement(entry.x * carry, Math.max(-.09, entry.y * carry), entry.z * carry);
            } else bird.setDeltaMovement(0, bird.getDeltaMovement().y, 0);
            return true;
        }

        boolean down = stroke != WingStroke.FORWARD;
        if (until == 0) {
            boolean floor = !air || !level.noCollision(bird, bird.getBoundingBox().move(0, -1.3, 0));
            Vec3 axis = down ? (floor ? Vec3.ZERO : new Vec3(0, -1, 0)) : direction;
            if (stroke != WingStroke.DIVE || floor) FireFeatherEntity.wave(level, bird, attack, axis);
            if (down) level.sendParticles(ParticleTypes.SMALL_FLAME, bird.getX(), bird.getY() + .2, bird.getZ(),
                    15, .8, .18, .8, .09);
        }
        if (down) {
            if (air) {
                double lift = (stroke == WingStroke.DIVE ? .83 : .60) * Math.pow(.8, -until);
                bird.setDeltaMovement(0, bird.aerialRiding().clear(new Vec3(0, lift, 0)) ? lift : 0, 0);
            } else if (until == 0 && bird.aerialRiding().clear(new Vec3(0, 1.5, 0))) {
                bird.setDeltaMovement(0, .43, 0);
            }
        } else {
            Vec3 kick = direction.scale(-(air ? .74 : .59) * Math.pow(air ? .81 : .74, -until));
            double y = air ? Math.max(-.22, kick.y) : bird.getDeltaMovement().y;
            if (air && y < 0 && bird.aerialRiding().wingClearance(2) < 1.3) y = 0;
            if (air && y > 0 && !bird.aerialRiding().clear(new Vec3(0, y, 0))) y = 0;
            bird.setDeltaMovement(kick.x, y, kick.z);
        }
        return true;
    }

    private boolean plunge(ServerLevel level, int t, int until) {
        Vec3 flat = destination.subtract(bird.position()).multiply(1, 0, 1);
        Vec3 step = flat.scale(Math.min(1.0 / until, 1.18 / Math.max(.01, flat.length())));
        Vec3 probe = bird.position().add(step).add(0, .15, 0);
        var floor = level.clip(new ClipContext(probe, probe.add(0, -24, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, bird));
        double gap = Math.max(0, bird.getY() - Math.max(level.getMinY() + 2, floor.getLocation().y) - .32);
        double speed = Math.min(2.35, Math.max(1.15, -entry.y + .42) + .24 * t);
        boolean hold = t == 5 && gap > 9 && extra++ < 170 && bird.getY() > level.getMinY() + 4;
        double down = Math.min(speed, gap * (until > 4 ? 2.25 : 1) / until);
        if (hold) down = speed;
        bird.setDeltaMovement(step.add(0, -down, 0));
        return !hold;
    }
}
