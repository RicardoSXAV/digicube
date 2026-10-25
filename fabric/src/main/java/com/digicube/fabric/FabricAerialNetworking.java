package com.digicube.fabric;

import com.digicube.entity.ai.AerialInputPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Binds the aerial input channel; {@link AerialInputPayload#handle} accepts it only from the controlling owner. */
public final class FabricAerialNetworking {
    private FabricAerialNetworking() {}
    /** Register the input payload; its checks run on the server thread. */
    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(AerialInputPayload.TYPE,
                (payload, context) -> context.server().execute(() -> AerialInputPayload.handle(context.player(), payload)));
    }
}
