package com.digicube.neoforge;

import com.digicube.Constants;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge entry point (both client and dedicated server), the counterpart of the Fabric
 * module's {@code DigiCubeFabric}.
 *
 * <p>Keep this thin. Its job is to hand control to the shared initialisers and to subscribe
 * the handful of things that only exist on NeoForge.
 */
@Mod(Constants.MOD_ID)
public final class DigiCubeNeoForge {

    public DigiCubeNeoForge(IEventBus modBus) {
    }
}
