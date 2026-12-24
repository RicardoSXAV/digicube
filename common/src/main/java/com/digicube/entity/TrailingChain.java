package com.digicube.entity;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Inertial links in blocks relative to the moving root. Both visible tails and combat volumes use this solver. */
public final class TrailingChain {
    private TrailingChain() {}

    public interface Muscle {
        float stiffness();
        float tipStiffness();
        float damping();
        float drag();
        float sag();
        float bend();
        float rootBend();
        float hangs();
    }

    public static final float STEP = .25F;
    private static final float LOCAL = .85F;
    /**
     * A body that {@code hangs}: blocks over its height from which its points are lifted, the lift (a tick squared for
     * each block under that, and at most), and the share of its height no point goes under. Held up softly it curves
     * away from the ground within its bends; a hard floor at the height itself folded it where it met the plane.
     */
    public static final float HELD = .6F, LIFT = .22F, LIFT_MOST = .3F, HARD = .8F;

    /**
     * One frame of the tail, {@code dt} ticks in steps of at most {@link #STEP}: the root rides the clip's line from
     * {@code from} to {@code to}; every other point is pushed by its muscle, damping, drag and sag, then held at its
     * length from the point above, within its bend, above the floor; under {@code held} a point is lifted (a hanging body).
     */
    public static void simulate(Muscle tail, Vector3f[] p, Vector3f[] v, Vector3f[] from, Vector3f[] to, float dt, float[] length, float floor,
                                 float held) {
        int n = p.length - 1, steps = Math.max(1, (int) Math.ceil(dt / STEP));
        float h = dt / steps;
        // How fast the clip's line carries each point through the world: the swing is damped about it, not about still air.
        Vector3f[] carried = new Vector3f[n + 1];
        for (int k = 0; k <= n; k++) carried[k] = new Vector3f(to[k]).sub(from[k]).div(dt);
        Vector3f[] at = new Vector3f[n + 1], next = new Vector3f[n + 1];
        for (int step = 1; step <= steps; step++) {
            float f = (float) step / steps;
            for (int k = 0; k <= n; k++) at[k] = new Vector3f(from[k]).lerp(to[k], f);
            Quaternionf bent = new Quaternionf();
            for (int k = 1; k <= n; k++) {
                if (k >= 2) {
                    // the segment above, turned off its clip line: this one's line turns with it (a joint holds its own angle)
                    Vector3f line = new Vector3f(at[k - 1]).sub(at[k - 2]), now = new Vector3f(p[k - 1]).sub(p[k - 2]);
                    bent = new Quaternionf().slerp(new Quaternionf().rotationTo(line, now), LOCAL);
                }
                Vector3f aim = new Vector3f(at[k]).sub(at[k - 1]).rotate(bent).add(p[k - 1]);
                float stiffness = tail.stiffness() + (tail.tipStiffness() - tail.stiffness()) * (k - 1) / Math.max(1, n - 1);
                Vector3f push = new Vector3f(aim).sub(p[k]).mul(stiffness);
                push.sub(new Vector3f(v[k]).sub(carried[k]).mul(tail.damping()));
                push.sub(new Vector3f(v[k]).mul(tail.drag() * v[k].length()));
                push.y -= tail.sag();
                if (p[k].y < held) push.y += Math.min(LIFT_MOST, (held - p[k].y) * LIFT);
                v[k].add(push.mul(h));
                next[k] = new Vector3f(v[k]).mul(h).add(p[k]);
            }
            next[0] = new Vector3f(at[0]);
            boolean met = hold(tail, at, next, length, floor);
            // A hanging body met by its floor makes room for it further up: from its end to its root each link is
            // turned to within its bend of the one under it, then the whole is hung from the root again, a few times
            // over. Held where they met the plane alone, the links above came down on it steeply and the body folded there.
            float bend = (float) Math.toRadians(tail.bend());
            for (int pass = 0; met && tail.hangs() >= 0 && pass < ROOM; pass++) {
                for (int k = n - 1; k >= 1; k--) {
                    Vector3f under = new Vector3f(next[k + 1]).sub(next[k]), over = new Vector3f(next[k]).sub(next[k - 1]);
                    if (under.lengthSquared() < 1.0E-12F || over.lengthSquared() < 1.0E-12F) continue;
                    limit(under.normalize(), over.normalize(), bend);
                    next[k - 1].set(next[k]).sub(over.mul(length[k - 1]));
                }
                next[0].set(at[0]);
                met = hold(tail, at, next, length, floor);
            }
            for (int k = 1; k <= n; k++) {
                v[k].set(next[k]).sub(p[k]).div(h);
                p[k].set(next[k]);
            }
            p[0].set(at[0]);
            v[0].set(carried[0]);
        }
    }

    /** Times over a hanging body met by its floor makes room for it up its length. */
    private static final int ROOM = 4;

    /** From the root down: each point at its length from the one above, within its bend, above the floor. True when the floor held one. */
    private static boolean hold(Muscle tail, Vector3f[] at, Vector3f[] next, float[] length, float floor) {
        boolean held = false;
        for (int k = 1; k < next.length; k++) {
            Vector3f line = k == 1 ? new Vector3f(at[1]).sub(at[0]) : new Vector3f(next[k - 1]).sub(next[k - 2]);
            Vector3f along = new Vector3f(next[k]).sub(next[k - 1]);
            if (along.lengthSquared() < 1.0E-12F) along.set(line);
            limit(line.normalize(), along.normalize(), (float) Math.toRadians(k == 1 ? tail.rootBend() : tail.bend()));
            next[k].set(along).mul(length[k - 1]).add(next[k - 1]);
            if (next[k].y < floor && next[k - 1].y >= floor) {
                // along the ground: the point slides up onto it, keeping its distance from the one above
                float drop = next[k - 1].y - floor, flat = (float) Math.sqrt(Math.max(0, length[k - 1] * length[k - 1] - drop * drop));
                Vector3f level = new Vector3f(along.x, 0, along.z);
                if (level.lengthSquared() < 1.0E-8F) level.set(1, 0, 0);
                next[k].set(level.normalize().mul(flat)).add(next[k - 1].x, floor, next[k - 1].z);
                held = true;
            }
        }
        return held;
    }

    /** Turns unit vector {@code along} back toward unit vector {@code line} until they are at most {@code most} radians apart. */
    static void limit(Vector3f line, Vector3f along, float most) {
        float cos = Math.clamp(line.dot(along), -1, 1), angle = (float) Math.acos(cos);
        if (angle <= most) return;
        Vector3f axis = new Vector3f(line).cross(along);
        if (axis.lengthSquared() < 1.0E-10F) {
            // straight back on itself: any side will do
            axis.set(Math.abs(line.y) < .9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0)).cross(line);
        }
        along.set(line).rotateAxis(most, axis.normalize().x, axis.y, axis.z);
    }
}
