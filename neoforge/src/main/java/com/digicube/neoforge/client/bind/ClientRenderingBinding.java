package com.digicube.neoforge.client.bind;

import com.digicube.fabric.client.AerialMountClient;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.digivice.DigiviceLocator;
import com.digicube.fabric.client.party.PartyClient;
import net.neoforged.bus.api.IEventBus;

/**
 * Fabric API {@code client.rendering.v1} on NeoForge: entity renderers, model layers, HUD elements, render state
 * data and level rendering.
 */
public final class ClientRenderingBinding {

    private ClientRenderingBinding() {}

    public static void init(IEventBus modBus, PartyClient party, DigiviceLocator locator, DevClient dev,
                            AerialMountClient aerialMount) {
    }
}
