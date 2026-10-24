package com.digicube.fabric.client;

import com.digicube.Constants;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.evolution.EvolutionAudio;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.fabric.client.render.BreathAudio;
import com.digicube.fabric.client.render.BurnParticle;
import com.digicube.fabric.client.render.DroppedDigiviceRenderer;
import com.digicube.fabric.client.render.HoofBeats;
import com.digicube.fabric.client.render.InkParticle;
import com.digicube.fabric.client.render.PawFalls;
import com.digicube.fabric.client.render.PixelPlaneParticle;
import com.digicube.fabric.client.render.ShotAudio;
import com.digicube.fabric.client.render.SpinAudio;
import com.digicube.fabric.client.render.Stomps;
import com.digicube.fabric.client.render.SwimWake;
import com.digicube.fabric.client.render.WetSurfaces;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/**
 * Fabric client-only entry point. Renderers, key bindings, screens, model layers and
 * the shared client code's event handlers are registered here -- never from
 * {@link com.digicube.fabric.DigiCubeFabric}, which also runs on dedicated servers
 * where client classes do not exist. Which model layers, entity renderers and particle
 * providers exist is shared client code ({@link ClientRegistrations});
 * {@link FabricClientRegistrations} hands it to Fabric.
 */
public class DigiCubeFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        com.digicube.fabric.client.evolution.EvolutionRenderType.GRID.pipeline();
        com.digicube.fabric.client.render.SolidGlow.pipeline();
        var evolutionAudio = new EvolutionAudio();
        ClientTickEvents.END_CLIENT_TICK.register(evolutionAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> evolutionAudio.clear(client));
        var breathAudio = new BreathAudio();
        ClientTickEvents.END_CLIENT_TICK.register(breathAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> breathAudio.clear(client));
        PartyClient party = new PartyClient();
        com.digicube.fabric.client.party.FabricPartyClient.init(party);
        new StarterClient().init();
        com.digicube.fabric.client.mode.ModeSection.init();
        com.digicube.fabric.client.mode.ModeScreenShots.init();
        new com.digicube.fabric.client.digivice.DigiviceLocator().init();
        com.digicube.fabric.client.digivice.RecallVisuals.init();
        com.digicube.fabric.client.digivice.DigitamaVisuals.init(party::openEgg);
        com.digicube.fabric.client.digivice.DigiviceCursor.init();
        new DevClient().init();
        var aerialMount = new AerialMountClient();
        ClientTickEvents.START_CLIENT_TICK.register(aerialMount::tick);
        FabricHud.after(com.digicube.client.HudPlacements.Anchor.HOTBAR, Constants.id("aerial_mount"), aerialMount::draw);
        ClientTickEvents.END_CLIENT_TICK.register(FlightFeel::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> FlightFeel.clear(client));
        FabricClientRegistrations.particleProviders(PixelPlaneParticle.providers());
        FabricClientRegistrations.particleProviders(InkParticle.providers());
        com.digicube.fabric.client.render.InkedVisuals.init();
        FabricClientRegistrations.particleProviders(BurnParticle.providers());
        com.digicube.fabric.client.render.BurnedVisuals.init();
        com.digicube.fabric.client.render.ShockedBodies.init();
        var shotAudio = new ShotAudio();
        ClientTickEvents.END_CLIENT_TICK.register(shotAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> shotAudio.clear(client));
        com.digicube.fabric.client.render.CombatMarkBadges.init();
        ClientTickEvents.END_CLIENT_TICK.register(HoofBeats::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Stomps::tick);
        ClientTickEvents.END_CLIENT_TICK.register(PawFalls::tick);
        ClientTickEvents.END_CLIENT_TICK.register(SwimWake::tick);
        ClientTickEvents.END_CLIENT_TICK.register(WetSurfaces::tick);
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> WetSurfaces.submit(context.poseStack(), context.submitNodeCollector(),
                context.levelState().cameraRenderState));
        ClientTickEvents.END_CLIENT_TICK.register(SpinAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SpinAudio.clear(client));
        FabricClientRegistrations.modelLayers();
        FabricClientRegistrations.entityRenderers(DroppedDigiviceRenderer::new);

        Constants.LOG.info("DigiCube client initialised.");
    }
}
