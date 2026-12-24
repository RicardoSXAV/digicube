package com.digicube.neoforge.client;

import com.digicube.Constants;
import com.digicube.client.scenes.RenderDataScenario;
import com.digicube.fabric.client.AerialMountClient;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.digivice.DigitamaVisuals;
import com.digicube.fabric.client.digivice.DigiviceLocator;
import com.digicube.fabric.client.digivice.RecallVisuals;
import com.digicube.fabric.client.evolution.EvolutionAudio;
import com.digicube.fabric.client.evolution.EvolutionRenderType;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.render.BodyLightTerrain;
import com.digicube.fabric.client.render.BreathAudio;
import com.digicube.fabric.client.render.BurnedVisuals;
import com.digicube.fabric.client.render.CombatMarkBadges;
import com.digicube.fabric.client.render.IdleSprites;
import com.digicube.fabric.client.render.InkedVisuals;
import com.digicube.fabric.client.render.ShockedBodies;
import com.digicube.fabric.client.render.ShotAudio;
import com.digicube.fabric.client.render.SolidGlow;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.neoforge.client.bind.ClientEventLifecycleBinding;
import com.digicube.neoforge.client.bind.ClientKeyMappingBinding;
import com.digicube.neoforge.client.bind.ClientNetworkingBinding;
import com.digicube.neoforge.client.bind.ClientParticleBinding;
import com.digicube.neoforge.client.bind.ClientRenderingBinding;
import com.digicube.neoforge.client.bind.ClientScreenBinding;
import com.digicube.neoforge.client.bind.EventClientPlayerBinding;
import com.digicube.platform.Services;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

/**
 * NeoForge client entry point, the counterpart of the Fabric module's
 * {@code DigiCubeFabricClient}. NeoForge constructs it only on the physical client, after
 * {@link com.digicube.neoforge.DigiCubeNeoForge}.
 */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public final class DigiCubeNeoForgeClient {

    public DigiCubeNeoForgeClient(IEventBus modBus) {
        // One party session for the client, as in DigiCubeFabricClient: every family that touches it gets this one.
        PartyClient party = new PartyClient();
        // The other client objects more than one family uses, one each, in the order the Fabric client makes them.
        DigiviceLocator locator = new DigiviceLocator();
        DevClient dev = new DevClient();
        AerialMountClient aerialMount = new AerialMountClient();
        // The client objects both a tick and the disconnect reach, one each, in the order the Fabric client makes them.
        EvolutionAudio evolutionAudio = new EvolutionAudio();
        BreathAudio breathAudio = new BreathAudio();
        StarterClient starter = new StarterClient();
        ShotAudio shotAudio = new ShotAudio();
        // The shared preparation that needs no Fabric API, at the point of the client's start that has what it reads.
        modBus.addListener(RegisterRenderPipelinesEvent.class, event -> prepare(party, locator, dev));
        // One binding per client Fabric API family, in the order DigiCubeFabricClient first uses each.
        ClientEventLifecycleBinding.init(modBus, evolutionAudio, breathAudio, party, starter, locator, dev,
                aerialMount, shotAudio);
        ClientNetworkingBinding.init(modBus, evolutionAudio, breathAudio, party, starter, locator, dev, shotAudio);
        ClientKeyMappingBinding.init(modBus, party);
        EventClientPlayerBinding.init(modBus);
        ClientRenderingBinding.init(modBus, party, locator, dev, aerialMount);
        // The Fabric module's MixinHud: the recalled Digivice's name held back on NeoForge's selected item name layer.
        SelectedItemNameLayer.init(modBus);
        ClientScreenBinding.init(modBus);
        ClientParticleBinding.init(modBus);
        // The Fabric module's MixinCamera: the mount framing on NeoForge's detached camera distance.
        CameraDistanceListener.init();
        // Development only: the check that render states keep DigiCube's data until they are drawn.
        RenderDataScenario.init();

        Constants.LOG.info("DigiCube client initialised.");
    }

    /**
     * The shared client code's own preparation, in the order the Fabric client runs it. Fabric's initialiser runs on
     * the render thread with every registry filled; a {@code @Mod} constructor runs on a loading worker before both.
     * {@link RegisterRenderPipelinesEvent} is posted on the render thread while {@code Minecraft} is built, after the
     * registries and before the first resource reload, which compiles the pipelines these classes put among vanilla's.
     * They register them themselves, so nothing is handed to the event: it refuses a second one at the same location.
     */
    private static void prepare(PartyClient party, DigiviceLocator locator, DevClient dev) {
        EvolutionRenderType.GRID.pipeline();
        SolidGlow.pipeline();
        locator.init();
        RecallVisuals.init();
        DigitamaVisuals.init(party::openEgg);
        if (Services.PLATFORM.isDevelopmentEnvironment()) dev.init();
        InkedVisuals.prepare();
        BodyLightTerrain.available();
        BurnedVisuals.prepare();
        ShockedBodies.prepare();
        CombatMarkBadges.prepare();
        IdleSprites.prepare();
    }
}
