package com.digicube.neoforge.client;

import com.digicube.Constants;
import com.digicube.fabric.client.party.PartyClient;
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
        // One binding per client Fabric API family, in the order DigiCubeFabricClient first uses each.
        ClientEventLifecycleBinding.init(modBus);
        ClientNetworkingBinding.init(modBus);
        ClientKeyMappingBinding.init(modBus, party);
        EventClientPlayerBinding.init(modBus);
        ClientRenderingBinding.init(modBus);
        ClientScreenBinding.init(modBus);
        ClientParticleBinding.init(modBus);

        Constants.LOG.info("DigiCube client initialised.");
    }
}
