package com.digicube.client;

import com.digicube.entity.DigimonEntity;
import net.minecraft.client.Minecraft;

/** The mount's framing distance before vanilla clips the camera against walls. */
public final class MountCameraDistance {
    private MountCameraDistance() {}

    public static float adjust(float distance) {
        var player=Minecraft.getInstance().player;
        if (player==null || !(player.getVehicle() instanceof DigimonEntity mount)) return distance;
        // A flyer frames its whole spread: its sheet may set the distance, else one by its model's scale.
        if (mount.aerialMount()!=null) {
            float framing = Math.max(7.5F*mount.getBody().modelScale(),mount.getBody().mount().map(m->m.cameraDistance()).orElse(0F));
            if (mount.neverLands()) {
                float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
                float storm = mount.flightLook().sweep(partial);
                // Share the pullback with a long storm instead of adding both camera moves at full span.
                framing += storm + (1-storm/8)*1.35F*mount.flightLook().slipstream(partial);
            }
            return Math.max(distance,framing);
        }
        // A sheet may set its own: close enough that a big mount still fills the screen.
        float own=mount.getBody().mount().map(m->m.cameraDistance()).orElse(0F);
        if (own>0) return Math.max(distance,own);
        return mount.riderAttacks().isEmpty() ? distance : Math.max(distance,3F+Math.max(mount.getBbWidth(),mount.getBbHeight())*1.6F);
    }
}
