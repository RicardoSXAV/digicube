package com.digicube.fabric.dev;

import com.digicube.dev.DevActionPayload;
import com.digicube.dev.DevPanel;
import com.digicube.dev.BattleTest;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Fabric transport for the developer panel. The gate and the tools live in {@link DevPanel}. */
public final class FabricDevNetworking {
    private FabricDevNetworking() {}

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(DevActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> DevPanel.handle(context.server(), context.player(), payload)));
        ServerTickEvents.END_SERVER_TICK.register(BattleTest::tick);
        ServerTickEvents.END_SERVER_TICK.register(com.digicube.dev.ClipViewer::tick);
    }
}
