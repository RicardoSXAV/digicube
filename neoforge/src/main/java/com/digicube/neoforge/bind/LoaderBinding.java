package com.digicube.neoforge.bind;

import net.neoforged.bus.api.IEventBus;

/**
 * Fabric Loader ({@code net.fabricmc.loader.api}) on NeoForge, where the Fabric module asks {@code FabricLoader}
 * directly rather than through the platform helper.
 */
public final class LoaderBinding {

    private LoaderBinding() {}

    public static void init(IEventBus modBus) {
    }
}
