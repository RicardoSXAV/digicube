package com.digicube.entity;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Immutable emission history. A cancelled cast and a shot already in flight have separate clocks. */
public record FledglingFrame(long start, String clip, int stop, float entrySpeed,
                             List<Point> wing, Shot shot, List<Impact> impacts) {
    private static final Gson CODEC = new GsonBuilder().disableHtmlEscaping().create();
    public static final double SPEED = .52;
    public static final int EMISSION = 14;
    public static final int BURN = 42;
    public static final int SWEEP = 5;

    public record Point(double x, double y, double z) {
        public Point(Vec3 p) { this(round(p.x), round(p.y), round(p.z)); }
        private static double round(double x) { return Math.round(x * 4096) / 4096.; }
        public Vec3 vec() { return new Vec3(x,y,z); }
    }

    public record Impact(long time, Point at, Point normal, boolean flame) {}

    public record Shot(long time, Point mouth, Point direction, double length, Point wall, int emission) {
        public Vec3 at(double t) { return mouth.vec().add(direction.vec().scale(t)); }
        public double head(double age) { return Math.clamp(age * SPEED, 0, length); }
        public double tail(double age) { return head(age - emission); }
        public boolean live(double age) { return age >= 0 && age < length / SPEED + emission; }
        public static double radius(double d) { return .115 + .77 * Math.pow(Math.clamp(d / 6, 0, 1), .72); }
    }

    public String encode() { return CODEC.toJson(this); }
    public static FledglingFrame decode(String text) {
        return text.isEmpty() ? null : CODEC.fromJson(text, FledglingFrame.class);
    }
}
