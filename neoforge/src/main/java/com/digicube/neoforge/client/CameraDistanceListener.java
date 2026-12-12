package com.digicube.neoforge.client;

import com.digicube.client.MountCameraDistance;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The Fabric module's {@code MixinCamera} on NeoForge: the shared mount framing ({@link MountCameraDistance}) sets the
 * third-person camera's distance before vanilla clips it against walls. NeoForge's {@code Camera.alignWithEntity}
 * posts {@link CalculateDetachedCameraDistanceEvent} with vanilla's distance and hands what its listeners leave
 * straight to {@code getMaxZoom}, the argument Fabric's mixin changes at that method's head. The listener runs last,
 * so it frames the distance every other listener settled on, as the mixin sees it.
 */
public final class CameraDistanceListener {

    private CameraDistanceListener() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CalculateDetachedCameraDistanceEvent.class,
                event -> event.setDistance(MountCameraDistance.adjust(event.getDistance())));
    }
}
