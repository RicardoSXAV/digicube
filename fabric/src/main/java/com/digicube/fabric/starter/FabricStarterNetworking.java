package com.digicube.fabric.starter;

import com.digicube.starter.StarterChoicePayload;
import com.digicube.starter.StarterFlow;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Fabric transport for the first-partner prompt. The rules live in {@link StarterFlow}. */
public final class FabricStarterNetworking {
    private FabricStarterNetworking() {}

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(StarterChoicePayload.TYPE, (payload, context) ->
                context.server().execute(() -> StarterFlow.handle(context.server(), context.player(), payload)));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> StarterFlow.offer(server, handler.player, false));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> StarterFlow.disconnect(server, handler.player));
    }
}
