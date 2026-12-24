package com.digicube.entity;

import net.minecraft.world.phys.Vec3;

/** One decision, shared by the flight path, heat front and wing performance until recovery. */
public enum WingStroke {
    FORWARD, DOWN, DIVE;

    public static WingStroke choose(boolean air, Vec3 movement, Vec3 look, boolean descending) {
        // Looking down from a hover, descending gently and skimming level are all ordinary strokes.
        double speed = movement.length();
        if (air && speed >= .48 && movement.y <= -.30 && -movement.y >= .48 * speed
                && (look.y <= -.38 || descending) && movement.dot(look) >= 0) return DIVE;
        return look.y <= -.82 ? DOWN : FORWARD;
    }

    public String clip(boolean air) {
        return switch (this) {
            case FORWARD -> air ? "fire_flap_forward_air" : "fire_flap_forward";
            case DOWN -> air ? "fire_flap_down_air" : "fire_flap";
            case DIVE -> "fire_flap_air";
        };
    }
}
