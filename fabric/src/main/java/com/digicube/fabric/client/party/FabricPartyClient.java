package com.digicube.fabric.client.party;

import com.digicube.Constants;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.WindFrame;
import com.digicube.analyzer.AnalyzerDiscoveryPayload;
import com.digicube.client.HudPlacements;
import com.digicube.fabric.client.FabricHud;
import com.digicube.fabric.client.digivice.ScanToast;
import com.digicube.mode.DigiCubeModePayload;
import com.digicube.party.PartyHealthPayload;
import com.digicube.party.PartySnapshotPayload;
import com.digicube.scan.ScanToastPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;

/** Fabric registrations for the shared party session, rider input and their HUD elements. */
public final class FabricPartyClient {
    private FabricPartyClient() {}

    /** Register callbacks in their existing order, preserving each event phase and network scheduling. */
    public static void init(PartyClient party) {
        var category = party.initKeys(KeyMappingHelper::registerKeyMapping);
        RiderControls.initKeys(category, KeyMappingHelper::registerKeyMapping);
        ClientTickEvents.END_CLIENT_TICK.register(RiderControls::tick);
        // The attack button belongs to the mount while the rider's hand is free; use belongs to MixinMinecraft.
        ClientPreAttackCallback.EVENT.register((minecraft, player, clicks) -> RiderControls.takesMouse());
        FabricHud.after(HudPlacements.Anchor.CROSSHAIR, Constants.id("rider_aim"), (graphics, delta) -> RiderControls.reticle(graphics));
        ClientLifecycleEvents.CLIENT_STARTED.register(party::movePickBlock);
        ClientTickEvents.END_CLIENT_TICK.register(party::handleKeys);
        ClientPlayNetworking.registerGlobalReceiver(WindFrame.TYPE, (frame, context) ->
                context.client().execute(() -> {
                    var level = context.client().level;
                    if (level != null && level.getEntity(frame.entity()) instanceof DigimonEntity body) {
                        body.receiveWind(frame);
                        com.digicube.fabric.client.render.WindCurrent.particles(body,frame);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(PartySnapshotPayload.TYPE, (payload, context) ->
                context.client().execute(() -> party.receiveSnapshot(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(PartyHealthPayload.TYPE, (payload, context) ->
                context.client().execute(() -> party.receiveHealth(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(AnalyzerDiscoveryPayload.TYPE, (payload, context) ->
                context.client().execute(() -> party.discovered(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(ScanToastPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ScanToast.show(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(DigiCubeModePayload.TYPE, (payload, context) ->
                context.client().execute(() -> party.receiveMode(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> party.clear());
        ClientTickEvents.END_CLIENT_TICK.register(party::tick);
        FabricHud.replace(HudPlacements.Anchor.MOUNT_HEALTH, vanilla ->
                (graphics, delta) -> RiderAttacks.hud(graphics, delta, () -> vanilla.extractRenderState(graphics, delta)));
        FabricHud.after(HudPlacements.Anchor.HOTBAR, Constants.id("party"), party::draw);
    }
}
