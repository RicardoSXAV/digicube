package com.digicube.neoforge.client;

import com.digicube.Constants;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge client entry point, the counterpart of the Fabric module's
 * {@code DigiCubeFabricClient}. NeoForge constructs it only on the physical client.
 */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public final class DigiCubeNeoForgeClient {

    public DigiCubeNeoForgeClient(IEventBus modBus) {
    }
}
