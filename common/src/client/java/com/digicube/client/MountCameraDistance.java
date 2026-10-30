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
        if (mount.aerialMount()!=null) return Math.max(distance,Math.max(7.5F*mount.getBody().modelScale(),mount.getBody().mount().map(m->m.cameraDistance()).orElse(0F)));
        // A sheet may set its own: close enough that a big mount still fills the screen.
        float own=mount.getBody().mount().map(m->m.cameraDistance()).orElse(0F);
        if (own>0) return Math.max(distance,own);
        return mount.riderAttacks().isEmpty() ? distance : Math.max(distance,3F+Math.max(mount.getBbWidth(),mount.getBbHeight())*1.6F);
    }
}
