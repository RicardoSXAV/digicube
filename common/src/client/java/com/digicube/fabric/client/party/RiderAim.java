package com.digicube.fabric.client.party;

import com.digicube.entity.DigimonEntity;
import com.digicube.registry.DCItems;
import net.minecraft.client.player.LocalPlayer;

/**
 * What mounted combat's controls show the rest of the client: whether the rider's hand is free for the mount's attacks
 * (the hands rule, which the attack tiles' glyphs follow) and the spike wave the rider is aiming, which the mount's
 * renderer draws as a phantom. The controls set the aim every tick.
 */
public final class RiderAim {
    private RiderAim() {}

    /** The mount the spike wave is aimed from, its terrain heights and its yaw; no mount while nothing is aimed. */
    static DigimonEntity aimMount;
    static float[] aimHeights;
    static float aimYaw;

    /** The rider's hand is free for the mount's attacks: empty, or holding the Digivice. */
    static boolean handsFree(LocalPlayer player) {
        return player.getMainHandItem().isEmpty() || player.getMainHandItem().is(DCItems.DIGIVICE);
    }

    /**
     * Terrain heights of the spike wave the rider is aiming from {@code mount}, or null: the mount's renderer draws
     * the spikes there as a phantom, turned to where the rider looks.
     */
    public static float[] aimedWave(DigimonEntity mount) { return mount == aimMount ? aimHeights : null; }

    /** The yaw the aimed wave would run along: the rider's view, corrected for the fist it starts from. */
    public static float aimedWaveYaw() { return aimYaw; }
}
