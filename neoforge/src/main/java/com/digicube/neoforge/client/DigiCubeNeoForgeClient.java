package com.digicube.neoforge.client;

import com.digicube.Constants;
import com.digicube.client.scenes.RenderDataScenario;
import com.digicube.fabric.client.AerialMountClient;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.digivice.DigiviceLocator;
import com.digicube.fabric.client.evolution.EvolutionAudio;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.render.BreathAudio;
import com.digicube.fabric.client.render.ShotAudio;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.neoforge.client.bind.ClientEventLifecycleBinding;
import com.digicube.neoforge.client.bind.ClientKeyMappingBinding;
import com.digicube.neoforge.client.bind.ClientNetworkingBinding;
import com.digicube.neoforge.client.bind.ClientParticleBinding;
import com.digicube.neoforge.client.bind.ClientRenderingBinding;
import com.digicube.neoforge.client.bind.ClientScreenBinding;
import com.digicube.neoforge.client.bind.EventClientPlayerBinding;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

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
        // One binding per client Fabric API family, in the order DigiCubeFabricClient first uses each.
        ClientEventLifecycleBinding.init(modBus, evolutionAudio, breathAudio, party, starter, locator, dev,
                aerialMount, shotAudio);
        ClientNetworkingBinding.init(modBus, evolutionAudio, breathAudio, party, starter, locator, dev, shotAudio);
        ClientKeyMappingBinding.init(modBus, party);
        EventClientPlayerBinding.init(modBus);
        ClientRenderingBinding.init(modBus, party, locator, dev, aerialMount);
        ClientScreenBinding.init(modBus);
        ClientParticleBinding.init(modBus);
        // The Fabric module's MixinCamera: the mount framing on NeoForge's detached camera distance.
        CameraDistanceListener.init();
        // Development only: the check that render states keep DigiCube's data until they are drawn.
        RenderDataScenario.init();

        Constants.LOG.info("DigiCube client initialised.");
    }
}
