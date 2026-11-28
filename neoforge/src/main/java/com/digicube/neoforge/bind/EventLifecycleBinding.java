package com.digicube.neoforge.bind;

import com.digicube.dev.CombatScenario;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Fabric API {@code event.lifecycle.v1} on NeoForge: the server starting, server and level ticks (the wild spawner
 * and the headless scenarios among them), and entities loading.
 */
public final class EventLifecycleBinding {

    private EventLifecycleBinding() {}

    public static void init(IEventBus modBus) {
        // ServerTickEvents.END_LEVEL_TICK: LevelTickEvent.Post fires right after each level's tick, client levels too.
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) endLevelTick(level);
        });
    }

    /**
     * One listener calls every end-of-level-tick handler in the order DigiCubeFabric registers them, so the order
     * never depends on the bus: {@code WildSpawner::tick} comes before the scenarios.
     */
    private static void endLevelTick(ServerLevel level) {
        // Headless combat rehearsals on a development server (DIGICUBE_SCENARIO); inert otherwise.
        CombatScenario.tick(level);
    }
}
