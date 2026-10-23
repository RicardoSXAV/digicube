package com.digicube.fabric.client;

import com.digicube.Constants;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.fabric.client.render.BurnParticle;
import com.digicube.fabric.client.render.DroppedDigiviceRenderer;
import com.digicube.fabric.client.render.InkParticle;
import com.digicube.fabric.client.render.PixelPlaneParticle;
import net.fabricmc.api.ClientModInitializer;

/**
 * Fabric client-only entry point. Renderers, key bindings, screens and model
 * layers are registered here -- never from {@link com.digicube.fabric.DigiCubeFabric},
 * which also runs on dedicated servers where client classes do not exist. Which model
 * layers, entity renderers and particle providers exist is shared client code
 * ({@link ClientRegistrations}); {@link FabricClientRegistrations} hands it to Fabric.
 */
public class DigiCubeFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        com.digicube.fabric.client.evolution.EvolutionRenderType.GRID.pipeline();
        com.digicube.fabric.client.render.SolidGlow.pipeline();
        new com.digicube.fabric.client.evolution.EvolutionAudio().init();
        new com.digicube.fabric.client.render.BreathAudio().init();
        PartyClient party = new PartyClient();
        party.init();
        new StarterClient().init();
        com.digicube.fabric.client.mode.ModeSection.init();
        com.digicube.fabric.client.mode.ModeScreenShots.init();
        new com.digicube.fabric.client.digivice.DigiviceLocator().init();
        com.digicube.fabric.client.digivice.RecallVisuals.init();
        com.digicube.fabric.client.digivice.DigitamaVisuals.init(party::openEgg);
        com.digicube.fabric.client.digivice.DigiviceCursor.init();
        new DevClient().init();
        new AerialMountClient().init();
        FlightFeel.init();
        FabricClientRegistrations.particleProviders(PixelPlaneParticle.providers());
        FabricClientRegistrations.particleProviders(InkParticle.providers());
        com.digicube.fabric.client.render.InkedVisuals.init();
        FabricClientRegistrations.particleProviders(BurnParticle.providers());
        com.digicube.fabric.client.render.BurnedVisuals.init();
        com.digicube.fabric.client.render.ShockedBodies.init();
        new com.digicube.fabric.client.render.ShotAudio().init();
        com.digicube.fabric.client.render.CombatMarkBadges.init();
        com.digicube.fabric.client.render.HoofBeats.init();
        com.digicube.fabric.client.render.Stomps.init();
        com.digicube.fabric.client.render.PawFalls.init();
        com.digicube.fabric.client.render.SwimWake.init();
        com.digicube.fabric.client.render.WetSurfaces.init();
        com.digicube.fabric.client.render.SpinAudio.init();
        FabricClientRegistrations.modelLayers();
        FabricClientRegistrations.entityRenderers(DroppedDigiviceRenderer::new);

        Constants.LOG.info("DigiCube client initialised.");
    }
}
