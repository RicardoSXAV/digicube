package com.digicube.entity.ai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.Level;

/**
 * Vanilla flying navigation whose nodes are reached where vanilla reaches them, at the block centre, on every loader; see
 * {@link SteeringArrival#atCentre}. A loader may patch vanilla's own check (NeoForge measures it from the steering target,
 * half a block off for a body as wide as Birdramon). The centre is therefore asked here first, and vanilla's pass, run
 * when it is not reached, is left only its corner cutting and its stuck detection. A flier does not count the steering
 * target, as a walker does.
 */
public final class DigimonFlightNavigation extends FlyingPathNavigation {
    /** While vanilla's pass runs: no node is near enough for its own distance check. */
    private boolean centreAsked;

    /**
     * Bind the flying navigation to its creature.
     * @param mob the flying Digimon
     * @param level the level it flies in
     */
    public DigimonFlightNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected void followThePath() {
        // the reach vanilla gives a body of this width
        float width = mob.getBbWidth();
        maxDistanceToWaypoint = width > .75F ? width / 2 : .75F - width / 2;
        if (SteeringArrival.atCentre(mob, path.getNextNode(), maxDistanceToWaypoint, getMaxVerticalDistanceToWaypoint())) {
            path.advance();
            doStuckDetection(getTempMobPos());
            return;
        }
        centreAsked = true;
        try {
            super.followThePath();
        } finally {
            centreAsked = false;
        }
    }

    @Override
    public float getMaxVerticalDistanceToWaypoint() {
        return centreAsked ? -1 : super.getMaxVerticalDistanceToWaypoint();
    }
}
