package com.digicube.entity.ai;

import com.digicube.entity.DigimonEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * The paths of a body that never lands ({@code locomotion.flight.aloft}). Every goal goes on asking for the places it
 * always did (a spot beside the tamer, a stroll's patch of ground, a place to give room): each is lifted off the ground
 * to the body's travelling height before the path is found, so the same goals fly it. A flier does not thread every
 * block's centre: a point is done as it comes near or is passed, and the body steers at the furthest point ahead it can
 * see ({@link #aim}).
 */
public final class AloftNavigation extends FlyingPathNavigation {
    private final DigimonEntity body;
    /** Blocks from a point of the path at which it is done; from its last, at which the path is. */
    private static final double NEAR = 1.6, ARRIVE = .9;
    /** Points ahead the body may steer at when the way to them is open. */
    private static final int AHEAD = 8;

    public AloftNavigation(DigimonEntity body, Level level) {
        super(body, level);
        this.body = body;
        setCanFloat(false);
        setCanOpenDoors(false);
        // the way over a wall or round a hill is a long search in open air
        setMaxVisitedNodesMultiplier(SEARCH);
    }

    /** How much further than a walker's its searches for a path go. */
    private static final float SEARCH = 4;

    /** Blocks down from a point that count as its ground. */
    public static final int PROBE = 12;

    /**
     * Blocks from {@code feet} down to what is under it (a block's top or a liquid's surface), or {@link #PROBE} with
     * nothing that near.
     */
    public static double heightOver(DigimonEntity body, Vec3 feet) {
        var hit = body.level().clip(new ClipContext(feet.add(0, .05, 0), feet.add(0, -PROBE, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY, body));
        return hit.getType() == HitResult.Type.MISS ? PROBE : Math.max(0, feet.y - hit.getLocation().y);
    }

    /**
     * A place a goal asked for, lifted to the body's travelling height over the ground there, under any ceiling; beside
     * its tamer, to the low hover it will hold there (a path ending over its resting place is never arrived at).
     */
    private BlockPos lifted(BlockPos target) {
        var flight = body.getLocomotion().flight();
        if (flight == null || flight.aloft() == null) return target;
        Vec3 feet = Vec3.atBottomCenterOf(target);
        double over = heightOver(body, feet);
        var owner = body.getOwner();
        double near = body.getLocomotion().followStartDistance() + 1;
        boolean beside = owner != null && owner.isAlive() && owner.level() == body.level() && owner.distanceToSqr(feet) < near * near;
        double rise = Math.max(0, (beside ? flight.aloft().low() : flight.aloft().travel()) - over);
        if (rise <= 0) return target;
        var up = body.level().clip(new ClipContext(feet.add(0, .05, 0), feet.add(0, rise + body.getBbHeight(), 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
        if (up.getType() != HitResult.Type.MISS) rise = Math.max(0, up.getLocation().y - feet.y - body.getBbHeight() - .1);
        return BlockPos.containing(feet.x, feet.y + rise, feet.z);
    }

    @Override protected Path createPath(Set<BlockPos> targets, int regionOffset, boolean above, int reach, float range) {
        var raised = new HashSet<BlockPos>();
        for (BlockPos target : targets) raised.add(lifted(target));
        Path found = super.createPath(raised, regionOffset, above, reach, range);
        if (found == null || found.canReach() || raised.size() != 1) return found;
        // the search gave up short of the place (a wall, a cliff): a flier goes over what a walker goes round
        BlockPos target = raised.iterator().next();
        BlockPos over = over(target);
        if (over == null) return found;
        Path climb = super.createPath(Set.of(over), regionOffset, above, reach, range);
        return climb != null && climb.canReach() ? climb : found;
    }

    /** Blocks up it looks for a way over, and blocks ahead that way must be open. */
    private static final int OVER = 14, OPEN = 5;

    /**
     * A place to fly to first when no path reaches {@code target}: straight up from the body, the lowest height from which
     * the way toward the target is open for a few blocks, and a little along it. Null when the way is open where the body
     * is (it is not a wall that stops it) or nothing above is open.
     */
    private BlockPos over(BlockPos target) {
        Vec3 at = mob.position();
        Vec3 way = Vec3.atBottomCenterOf(target).subtract(at).multiply(1, 0, 1);
        if (way.lengthSqr() < OPEN * OPEN) return null;
        way = way.normalize();
        if (isClearForMovementBetween(mob, at, at.add(way.scale(OPEN)), true)) return null;
        for (int up = 1; up <= OVER; up++) {
            Vec3 from = at.add(0, up, 0);
            if (!isClearForMovementBetween(mob, at, from, true)) return null;
            if (isClearForMovementBetween(mob, from, from.add(way.scale(OPEN)), true)) {
                Vec3 place = from.add(0, 1, 0).add(way.scale(2));
                return BlockPos.containing(place);
            }
        }
        return null;
    }

    /** A stroll or a retreat picks ground to go to, as a walker's does; the path is flown over it. */
    @Override public boolean isStableDestination(BlockPos pos) {
        return level.getBlockState(pos.below()).isSolidRender();
    }

    @Override protected void followThePath() {
        Vec3 at = getTempMobPos();
        // of the next few points, the furthest the body is near or has gone by takes every one before it with it: a
        // body that swung wide of its path picks it up where it is, not where it left it
        int index = path.getNextNodeIndex(), last = path.getNodeCount() - 1, done = -1;
        for (int k = index; k <= Math.min(last, index + AHEAD); k++) {
            Vec3 node = path.getEntityPosAtNode(mob, k);
            double reach = k == last ? ARRIVE : NEAR;
            double away = at.distanceToSqr(node);
            if (away < reach * reach) done = k;
            else if (k < last && away < PASSED * PASSED && node.subtract(at).dot(path.getEntityPosAtNode(mob, k + 1).subtract(node)) < 0) done = k;
        }
        if (done >= 0) path.setNextNodeIndex(done + 1);
        doStuckDetection(at);
    }

    /** Blocks from a point of the path within which going by it counts. */
    private static final double PASSED = 7;

    /** Where the body steers now: the furthest of the next few points of its path with the way to it open; null with no path. */
    public Vec3 aim() {
        if (path == null || path.isDone()) return null;
        Vec3 at = getTempMobPos();
        int index = path.getNextNodeIndex(), most = Math.min(path.getNodeCount() - 1, index + AHEAD);
        Vec3 aim = path.getEntityPosAtNode(mob, index);
        for (int k = index + 1; k <= most; k++) {
            Vec3 point = path.getEntityPosAtNode(mob, k);
            if (!isClearForMovementBetween(mob, at, point, true)) break;
            aim = point;
        }
        return aim;
    }

    /**
     * Blocks from the body to where its path is going: its last point, or the place asked for when the path found only
     * ran out of search short of it (the goal asks again from there, so the body does not slow down for the path's end);
     * 0 with no path.
     */
    public double remaining() {
        if (path == null || path.isDone()) return 0;
        Vec3 at = getTempMobPos();
        Vec3 end = path.getEntityPosAtNode(mob, path.getNodeCount() - 1);
        if (path.canReach()) return at.distanceTo(end);
        if (path != judged) {
            // a path that stops short against something is slowed down for; one that only ran out of search is not
            judged = path;
            Vec3 on = Vec3.atBottomCenterOf(path.getTarget()).subtract(end);
            stopped = on.lengthSqr() > 1 && !isClearForMovementBetween(mob, end, end.add(on.normalize().scale(2.5)), true);
        }
        return stopped ? at.distanceTo(end) : at.distanceTo(Vec3.atBottomCenterOf(path.getTarget()));
    }

    private Path judged;
    private boolean stopped;
}
