package com.digicube.fabric.client.digivice;

import com.digicube.digivice.DigiviceLocatorPayload;
import com.digicube.digivice.DigiviceRecallPayload;
import com.digicube.digivice.DigiviceRemovedPayload;
import com.digicube.scan.DigitamaUsePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import java.util.UUID;
import java.util.function.Consumer;

/** Fabric registrations for the shared Digivice effects, kept in their client initialization order. */
public final class FabricDigiviceClient {
    private FabricDigiviceClient() {}

    public static void initLocator() {
        DigiviceLocator locator = new DigiviceLocator();
        locator.init();
        ClientPlayNetworking.registerGlobalReceiver(DigiviceLocatorPayload.TYPE, (payload, context) ->
                context.client().execute(() -> locator.accept(payload)));
        ClientPlayNetworking.registerGlobalReceiver(DigiviceRemovedPayload.TYPE, (payload, context) ->
                context.client().execute(() -> locator.remove(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> locator.clear());
        ClientTickEvents.END_CLIENT_TICK.register(client -> locator.tick());
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> locator.submit(context.poseStack(),
                context.submitNodeCollector(), context.levelState().cameraRenderState));
    }

    public static void initRecall() {
        RecallVisuals.init();
        ClientPlayNetworking.registerGlobalReceiver(DigiviceRecallPayload.TYPE, (packet, context) ->
                context.client().execute(() -> RecallVisuals.begin(context.client(), packet)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(RecallVisuals::clear));
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> RecallVisuals.submit(context.poseStack(),
                context.submitNodeCollector(), context.levelState().cameraRenderState));
    }

    public static void initDigitama(Consumer<UUID> open) {
        DigitamaVisuals.init(open);
        ClientPlayNetworking.registerGlobalReceiver(DigitamaUsePayload.TYPE, (packet, context) ->
                context.client().execute(() -> DigitamaVisuals.begin(context.client(), packet)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(DigitamaVisuals::clear));
        ClientTickEvents.END_CLIENT_TICK.register(DigitamaVisuals::tick);
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> DigitamaVisuals.submit(context.poseStack(),
                context.submitNodeCollector()));
    }

    public static void initCursor() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> DigiviceCursor.joined());
        ClientTickEvents.END_CLIENT_TICK.register(DigiviceCursor::tick);
    }
}
