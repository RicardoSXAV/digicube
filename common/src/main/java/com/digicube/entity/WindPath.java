package com.digicube.entity;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A bounded ribbon of real plume positions. Both sides traverse the same interpolant by distance, never by age. */
public final class WindPath {
    private final List<Vec3> knots;
    private final List<Vec3> curve;
    private final double[] distances;

    public WindPath(List<Vec3> points) {
        knots = List.copyOf(points);
        curve = new ArrayList<>();
        if (!knots.isEmpty()) curve.add(knots.getFirst());
        for (int i = 1; i < knots.size(); i++) {
            Vec3 a = knots.get(i-1), b = knots.get(i);
            Vec3 u = b.subtract(knots.get(Math.max(i-2, 0))).scale(.5);
            Vec3 v = knots.get(Math.min(i+1, knots.size()-1)).subtract(a).scale(.5);
            double chord = a.distanceTo(b);
            if (u.length() > chord) u = u.normalize().scale(chord);
            if (v.length() > chord) v = v.normalize().scale(chord);
            for (int j = 1; j <= 4; j++) {
                double t = j * .25;
                curve.add(a.lerp(b, t*t*(3-2*t)).add(u.scale(t*(1-t)*(1-t))).subtract(v.scale(t*t*(1-t))));
            }
        }
        distances = new double[curve.size()];
        for (int i = 1; i < curve.size(); i++) distances[i] = distances[i-1] + curve.get(i-1).distanceTo(curve.get(i));
    }

    public List<Vec3> knots() { return knots; }
    public double length() { return distances.length == 0 ? 0 : distances[distances.length-1]; }
    public boolean empty() { return curve.isEmpty(); }
    public Vec3 at(double d) {
        if (d <= 0) return curve.getFirst();
        if (d >= length()) return curve.getLast();
        int k = java.util.Arrays.binarySearch(distances, d);
        if (k >= 0) return curve.get(k);
        k = -k-1;
        return curve.get(k-1).lerp(curve.get(k), (d-distances[k-1])/(distances[k]-distances[k-1]));
    }

    public Vec3 tangent(double d) {
        Vec3 delta = at(d+.2).subtract(at(d-.2));
        return delta.lengthSqr() < 1e-8 ? new Vec3(0,0,1) : delta.normalize();
    }

    public WindPath add(Vec3 tip, double limit) {
        var copy = new ArrayList<>(knots);
        if (!copy.isEmpty() && tip.distanceToSqr(copy.getLast()) > 100) copy.clear();
        if (copy.isEmpty() || tip.distanceToSqr(copy.getLast()) > .0001) copy.add(tip);
        else copy.set(copy.size()-1, tip);
        var path = new WindPath(copy);
        // Clip between the two oldest samples so the start advances smoothly even at boost speed.
        for (int pass = 0; pass < 4 && path.length() > limit + 1e-5; pass++) {
            double excess = path.length()-limit;
            int i = 0;
            while (i+1 < copy.size()-1 && path.distances[(i+1)*4] <= excess) i++;
            Vec3 first = path.at(excess);
            copy.subList(0,i+1).clear();
            if (first.distanceToSqr(copy.getFirst()) > 1e-8) copy.addFirst(first);
            path = new WindPath(copy);
        }
        return path;
    }
}
