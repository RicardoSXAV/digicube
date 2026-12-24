package com.digicube.entity.ai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Node arrival judged against the point navigation actually steers toward.
 *
 * <p>Vanilla steers a body wider than a block to a block corner (the node plus half of
 * the rounded-up width) yet only counts the block centre as reached, within half the
 * width. For a 1.1-block body that leaves five hundredths of a block of slack: the
 * creature overshoots the corner, turns back through the tiny remaining offset, and
 * appears to spin in place until the path is dropped. Checking the steering target as
 * well lets such a body finish every node it was sent to.
 *
 * <p>The block centre is checked here too, because a loader may patch vanilla's own check
 * (NeoForge measures it from the steering target). A node then counts as reached at either
 * point on every loader; where vanilla measured the centre itself, asking again changes nothing.
 */
public final class SteeringArrival {
    private SteeringArrival() {}

    /**
     * Whether a creature stands at the point it is being steered toward.
     * @param mobPos the creature position
     * @param target the position navigation steers toward for the next node
     * @param node the next node
     * @param horizontal maximum horizontal distance per axis, as vanilla uses for the block centre
     * @param vertical maximum vertical distance to the node
     * @return whether the node counts as reached
     */
    public static boolean reached(Vec3 mobPos, Vec3 target, Node node, float horizontal, float vertical) {
        return Math.abs(mobPos.x - target.x) < horizontal && Math.abs(mobPos.z - target.z) < horizontal
                && Math.abs(mobPos.y - node.y) < vertical;
    }

    /**
     * Whether a creature stands at a node's block centre, where vanilla counts it as reached.
     * @param mob the creature following the path
     * @param node the next node
     * @param horizontal maximum horizontal distance per axis from the block centre
     * @param vertical maximum vertical distance to the node
     * @return whether the node counts as reached
     */
    public static boolean atCentre(Mob mob, Node node, float horizontal, float vertical) {
        return reached(mob.position(), new Vec3(node.x + .5, node.y, node.z + .5), node, horizontal, vertical);
    }

    /**
     * After the vanilla check has run, advance past a node the creature has reached at its block
     * centre or its steering target. Does nothing when vanilla already advanced or finished.
     * @param path the current path, possibly dropped by stuck detection
     * @param mob the creature following it
     * @param indexBefore the next node index before the vanilla check
     * @param centre maximum horizontal distance per axis from the block centre: the navigation's own, as vanilla uses
     * @param steering maximum horizontal distance per axis from the steering target
     * @param vertical maximum vertical distance to the node
     */
    public static void advance(Path path, Mob mob, int indexBefore, float centre, float steering, float vertical) {
        if (path == null || path.isDone() || path.getNextNodeIndex() != indexBefore) return;
        Node node = path.getNextNode();
        if (atCentre(mob, node, centre, vertical)
                || reached(mob.position(), path.getNextEntityPos(mob), node, steering, vertical)) {
            path.advance();
        }
    }

    /**
     * {@link #advance(Path, Mob, int, float, float, float)} with one distance for the block centre and the steering target.
     * @param path the current path, possibly dropped by stuck detection
     * @param mob the creature following it
     * @param indexBefore the next node index before the vanilla check
     * @param horizontal maximum horizontal distance per axis
     * @param vertical maximum vertical distance to the node
     */
    public static void advance(Path path, Mob mob, int indexBefore, float horizontal, float vertical) {
        advance(path, mob, indexBefore, horizontal, horizontal, vertical);
    }
}
