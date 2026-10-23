package com.digicube.neoforge.bind;

import net.neoforged.bus.api.IEventBus;

/**
 * Fabric API {@code event.lifecycle.v1} on NeoForge: the server starting, server and level ticks (the wild spawner
 * and the headless scenarios among them), and entities loading.
 */
public final class EventLifecycleBinding {

    private EventLifecycleBinding() {}

    public static void init(IEventBus modBus) {
    }
}
