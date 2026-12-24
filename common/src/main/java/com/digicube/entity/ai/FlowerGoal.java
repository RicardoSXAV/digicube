package com.digicube.entity.ai;

import com.digicube.digimon.FlowerHabits;
import com.digicube.entity.AttackGeometry;
import com.digicube.entity.DigimonEntity;
import com.digicube.world.BorrowedFlowers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * A partner that likes flowers ({@link FlowerHabits}) notices one near it, walks over, picks it, smells it, is happy with it
 * and plants it back on the very spot. A rare surprise: it only wants one after a long, uneven wait spent out in the world
 * (saved with it), and even then only now and then when one is near ({@link #canUse}). It does so in peace only: calm, on dry
 * land, near its tamer, not told to stand still, ridden or evolving; a blow, an enemy, an order or the tamer walking off ends
 * it at once.
 *
 * <p>The flower is only borrowed ({@link BorrowedFlowers}): the block never leaves the world, so any small flower will do,
 * whoever planted it, and whenever the habit ends the flower is seen in the ground again. If the spot has changed by the time
 * it would bring the flower back down (somebody broke the flower or built there), the world as it is wins: the flower in its
 * hand falls apart and nothing is planted. One flower serves one Digimon at a time.
 */
public final class FlowerGoal extends Goal {
    /** Blocks it notices a flower within, and blocks of rise. */
    private static final int NOTICE = 6, RISE = 1;
    /** Blocks its tamer may be off at most. */
    private static final double TAMER = 10;

    /** Whether {@code mob} goes on with a flower it is busy with rather than follow {@code tamer}, still within reach. */
    static boolean keepsAt(DigimonEntity mob, LivingEntity tamer) {
        return mob.flowerAt() != null && mob.distanceToSqr(tamer) < TAMER * TAMER;
    }

    /**
     * Ticks it walks to a flower for at most, ticks it takes to set itself before it, and ticks until it asks again when kept
     * from one it was told to want.
     */
    private static final int WALK = 160, SETTLE = 24, RETRY = 20;

    private final DigimonEntity mob;
    private final FacingWalk walk;
    private BlockPos flower;
    /** The flower as it was seen: until it is in the hand it must still be this, and this is what is planted. */
    private BlockState seen;
    private Vec3 stand;
    private float yaw;
    private int walked, settled, hurtAt;

    public FlowerGoal(DigimonEntity mob) {
        this.mob = mob;
        walk = new FacingWalk(mob);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        var habit = FlowerHabits.get(mob.getSpeciesId());
        if (habit == null || mob.flowerWait() > 0 || !(mob.level() instanceof ServerLevel level) || !atPeace() || !mob.calm()) return false;
        // Asked again in a while, flower or not; a flower in sight still only catches its eye now and then.
        mob.setFlowerWait(habit.ask());
        if (!find(level, habit)) { mob.setFlowerWait(mob.flowerWanted() ? 10 : habit.ask() / 6); return false; }
        return mob.flowerWanted() || mob.getRandom().nextFloat() < habit.chance();
    }

    private boolean atPeace() {
        LivingEntity tamer = mob.getOwner();
        return tamer != null && tamer.isAlive() && !tamer.isSpectator() && mob.distanceToSqr(tamer) < TAMER * TAMER && mob.getTarget() == null
                && !mob.isAttacking() && !mob.hasStandingOrder() && !mob.isHolding() && !mob.isVehicle() && !mob.isPassenger() && mob.onGround()
                && !mob.isInWater() && !mob.evolutionLocked() && !mob.isLeashed();
    }

    /** Picks the flower and the spot it stands at to pick it; false when none near will do. */
    private boolean find(ServerLevel level, FlowerHabits.Habit habit) {
        int looked = 0;
        for (BlockPos pos : BorrowedFlowers.near(level, mob.blockPosition(), NOTICE, RISE)) {
            if (taken(level, pos)) continue;
            if (looked++ >= 4) return false;
            if (place(level, pos, habit)) { flower = pos; seen = level.getBlockState(pos); return true; }
        }
        return false;
    }

    /** Another Digimon is already busy with the flower at {@code pos}. */
    private boolean taken(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(DigimonEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(NOTICE * 2),
                other -> other != mob && pos.equals(other.flowerAt())).isEmpty();
    }

    /** Finds the side to pick the flower at {@code pos} from: level with it, room for the body, a way there, near the tamer. */
    private boolean place(ServerLevel level, BlockPos pos, FlowerHabits.Habit habit) {
        BlockState state = level.getBlockState(pos);
        Vec3 foot = Vec3.atBottomCenterOf(pos).add(state.getOffset(pos).multiply(1, 0, 1));
        float first = AttackGeometry.yaw(mob.position(), foot);
        double far = mob.getLocomotion().followStartDistance() - .5;
        for (int turn : new int[]{0, 45, -45, 90, -90, 135, -135, 180}) {
            float facing = Mth.wrapDegrees(first + turn);
            Vec3 spot = foot.subtract(offset(habit.bed(), facing));
            var box = mob.getDimensions(mob.getPose()).makeBoundingBox(spot);
            if (spot.distanceToSqr(mob.getOwner().position()) > far * far || !level.noCollision(mob, box.deflate(.02)) || level.containsAnyLiquid(box)) continue;
            BlockPos under = BlockPos.containing(spot.x, spot.y - .5, spot.z);
            var floor = level.getBlockState(under).getCollisionShape(level, under);
            if (floor.isEmpty() || Math.abs(under.getY() + floor.max(net.minecraft.core.Direction.Axis.Y) - foot.y) > .07) continue;
            var path = mob.getNavigation().createPath(spot.x, spot.y, spot.z, 0);
            if (spot.distanceToSqr(mob.position()) > 1 && (path == null || !path.canReach())) continue;
            stand = spot;
            yaw = facing;
            return true;
        }
        return false;
    }

    /** {@code bed} (x to the left, z ahead) of a body facing {@code yaw}, in the world. */
    private static Vec3 offset(Vec3 bed, float yaw) {
        double r = Math.toRadians(yaw), sin = Math.sin(r), cos = Math.cos(r);
        return new Vec3(bed.x * cos - bed.z * sin, 0, bed.x * sin + bed.z * cos);
    }

    @Override
    public void start() {
        walked = settled = 0;
        hurtAt = mob.getLastHurtByMobTimestamp();
        mob.setFlowerAt(flower);
        mob.getNavigation().moveTo(stand.x, stand.y, stand.z, mob.strollModifier() * 1.5);
    }

    @Override
    public boolean canContinueToUse() {
        if (flower == null || !atPeace() || mob.getLastHurtByMobTimestamp() != hurtAt || mob.hurtTime > 0) return false;
        // until it is in its hand the flower must still be there as it was seen
        return mob.flowerTick() >= FlowerHabits.get(mob.getSpeciesId()).pick() || mob.level().getBlockState(flower).equals(seen);
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        // the selector only asks whether to go on every other tick: an end found on the last one waits for it here
        if (flower == null) return;
        var habit = FlowerHabits.get(mob.getSpeciesId());
        var level = (ServerLevel) mob.level();
        if (mob.flowerTick() < 0) {
            Vec3 off = stand.subtract(mob.position()).multiply(1, 0, 1);
            if (settled == 0 && off.horizontalDistance() > .45) {
                mob.getLookControl().setLookAt(flower.getX() + .5, flower.getY() + .3, flower.getZ() + .5);
                if (++walked > WALK) { flower = null; return; }
                if (mob.getNavigation().isDone()) {
                    if (off.horizontalDistance() < 1.2) settled = 1;
                    else if (!mob.getNavigation().moveTo(stand.x, stand.y, stand.z, mob.strollModifier() * 1.5)) flower = null;
                }
                return;
            }
            // The last steps: onto the very spot, facing it, at a creep.
            rest();
            face(Mth.approachDegrees(mob.getYRot(), yaw, 12));
            double left = off.horizontalDistance();
            if (left > .01) mob.move(MoverType.SELF, left > .045 ? off.scale(.045 / left) : off);
            if (++settled > SETTLE && left > .12) { flower = null; return; }
            if (left <= .02 && Math.abs(Mth.wrapDegrees(yaw - mob.getYRot())) < 1) mob.holdFlower(seen);
            return;
        }
        rest();
        face(yaw);
        int tick = mob.flowerTick();
        if (tick == habit.pick()) {
            crumbs(level, 4);
            mob.borrowFlower();
            mob.setFlowerWait(Mth.nextInt(mob.getRandom(), habit.waits()[0], habit.waits()[1]));
        }
        // somebody changed the spot while it smelled the flower: the world wins, and the flower in its hand falls apart
        if (tick == habit.lower() && !level.getBlockState(flower).equals(seen)) {
            petals(level, mob.position().add(offset(new Vec3(.45, 0, .45), yaw)).add(0, .75, 0));
            flower = null;
            return;
        }
        if (tick == habit.press()) crumbs(level, 3);
        if (tick == habit.plant()) mob.returnFlower();
        if (tick >= habit.length()) flower = null;
    }

    /** No path and no way left on it: a drift of a few hundredths would take the beak off the flower. */
    private void rest() {
        walk.halt(yaw);
        mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
    }

    private void face(float yaw) {
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
        mob.yHeadRot = yaw;
    }

    /** A few crumbs of the ground the flower stands in, as its stem leaves it or is pressed back in. */
    private void crumbs(ServerLevel level, int count) {
        BlockState ground = level.getBlockState(flower.below());
        if (ground.isAir()) return;
        Vec3 at = Vec3.atBottomCenterOf(flower).add(seen.getOffset(flower).multiply(1, 0, 1));
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + .02, at.z, count, .06, .01, .06, .03);
    }

    private void petals(ServerLevel level, Vec3 at) {
        mob.heldFlower().ifPresent(state -> level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, 6, .12, .12, .12, .02));
    }

    @Override
    public void stop() {
        // however it ends, the flower is seen in the ground again (if it is still there)
        mob.returnFlower();
        // asked for a flower and kept from it on the way (the tamer near, a goal before it): it tries again soon
        if (mob.flowerWanted()) mob.setFlowerWait(RETRY);
        mob.setFlowerAt(null);
        mob.holdFlower(null);
        mob.getNavigation().stop();
        flower = null;
    }
}
