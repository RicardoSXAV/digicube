package com.digicube.fabric.client;

import com.digicube.Constants;
import com.digicube.client.HudPlacements;
import com.digicube.dev.DevStatePayload;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.platform.Services;
import com.digicube.starter.StarterOfferPayload;
import com.digicube.starter.StarterResultPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Fabric callbacks for the shared developer panel and first-partner prompt. */
public final class FabricPanelClients {
    private FabricPanelClients() {}

    public static void initDev() {
        DevClient dev = new DevClient();
        if (!Services.PLATFORM.isDevelopmentEnvironment()) return;
        dev.init();
        ClientPlayNetworking.registerGlobalReceiver(DevStatePayload.TYPE, (payload, context) ->
                context.client().execute(() -> dev.receive(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> dev.clear());
        ClientTickEvents.END_CLIENT_TICK.register(client -> dev.tick());
        FabricHud.after(HudPlacements.Anchor.HOTBAR, Constants.id("dev_battle"),
                (graphics, delta) -> dev.drawBattle(graphics));
    }

    public static void initStarter() {
        StarterClient starter = new StarterClient();
        ClientPlayNetworking.registerGlobalReceiver(StarterOfferPayload.TYPE, (payload, context) ->
                context.client().execute(() -> starter.offer(payload)));
        ClientPlayNetworking.registerGlobalReceiver(StarterResultPayload.TYPE, (payload, context) ->
                context.client().execute(() -> starter.receive(context.client(), payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> starter.clear());
        ClientTickEvents.END_CLIENT_TICK.register(starter::tick);
    }
}
