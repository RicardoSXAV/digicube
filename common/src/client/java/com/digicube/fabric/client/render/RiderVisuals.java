package com.digicube.fabric.client.render;

import com.digicube.fabric.client.model.AnimatedRiderModel.RiderPose;
import com.digicube.platform.ClientServices;
import com.digicube.platform.services.RenderDataKey;

/** Per-render passenger data; never stores a player or world globally. */
public final class RiderVisuals {
    /** Custom pose is present only while riding a model that supplies one. */
    public static final RenderDataKey<RiderPose> POSE = ClientServices.PLATFORM.renderDataKey();
    /** Degrees the seat has turned with the mount's animation (a spinning strike); the rider's body turns with it. */
    public static final RenderDataKey<Float> YAW = ClientServices.PLATFORM.renderDataKey();
    /** Degrees the rider tips with the seat (nose down, right side down), for a mount whose catalog asks it (rider.lean). */
    public static final RenderDataKey<float[]> LEAN = ClientServices.PLATFORM.renderDataKey();

    private RiderVisuals() {}
}
