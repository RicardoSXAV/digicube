package com.digicube.neoforge.bind;

import com.digicube.dev.BattleTest;
import com.digicube.dev.ClipViewer;
import com.digicube.dev.CombatScenario;
import com.digicube.digivice.Digivices;
import com.digicube.mode.DigiCubeModes;
import com.digicube.party.PartyManager;
import com.digicube.party.PartyNetworking;
import com.digicube.spawn.WildSpawner;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Fabric API {@code event.lifecycle.v1} on NeoForge: the server starting, the server and level ticks (the wild spawner
 * and the headless scenarios among them), and entities loading into and leaving a server level.
 *
 * <p>Where each Fabric event is posted, and what stands for it here:
 * <ul>
 *   <li>{@code SERVER_STARTED}: {@link ServerStartedEvent}, in {@code MinecraftServer.runServer} right after
 *       {@code initServer}. Fabric's comes two statements later, once the tick clock is set and the status icon read;
 *       both come before the first tick.</li>
 *   <li>{@code END_SERVER_TICK}: {@link ServerTickEvent.Post}, the last statement of {@code tickServer}, where
 *       Fabric's is.</li>
 *   <li>{@code END_LEVEL_TICK}: {@link LevelTickEvent.Post}, posted for each level right after its tick, as Fabric's
 *       end of {@code ServerLevel.tick} is, but outside vanilla's "Exception ticking world" wrapper and for client
 *       levels too, so only server levels are passed on.</li>
 *   <li>{@code ALLOW_LOAD}: {@link EntityJoinLevelEvent}, cancelled to refuse, posted at the head of
 *       {@code PersistentEntitySectionManager.addEntity} as Fabric's is; it also comes on the client, which is skipped,
 *       and for players, whom both handlers let in.</li>
 *   <li>{@code ENTITY_LOAD} and {@code ENTITY_UNLOAD}: NeoForge has no event at Fabric's points, so
 *       {@code com.digicube.neoforge.mixin.MixinServerLevelEntityCallbacks} calls {@link #entityLoad} at the end of
 *       {@code ServerLevel.EntityCallbacks.onTrackingStart} and {@link #entityUnload} at the head of
 *       {@code onTrackingEnd}.</li>
 * </ul>
 *
 * <p>Each event has one listener here that calls its handlers in the order the Fabric entry points register them, so
 * the order never depends on the bus.
 */
public final class EventLifecycleBinding {

    private EventLifecycleBinding() {}

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> DigiCubeModes.adopt(event.getServer()));
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            if (event.getLevel() instanceof ServerLevel level && !allowLoad(event.getEntity(), level)) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> endServerTick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) endLevelTick(level);
        });
    }

    /** {@code ALLOW_LOAD}: the first handler that refuses keeps the entity out, and the later ones are not asked. */
    private static boolean allowLoad(Entity entity, ServerLevel level) {
        return Digivices.allowLoad(entity, level) && PartyManager.allowLoad(entity, level);
    }

    /** {@code ENTITY_LOAD}: the entity has started being tracked in {@code level}. */
    public static void entityLoad(Entity entity, ServerLevel level) {
        PartyManager.loaded(entity, level);
    }

    /** {@code ENTITY_UNLOAD}: the entity is about to stop being tracked in {@code level}. */
    public static void entityUnload(Entity entity, ServerLevel level) {
        PartyManager.unloaded(entity, level);
    }

    /** {@code END_SERVER_TICK}. */
    private static void endServerTick(MinecraftServer server) {
        Digivices.tick(server);
        PartyNetworking.tick(server);
        BattleTest.tick(server);
        ClipViewer.tick(server);
    }

    /** {@code END_LEVEL_TICK}: the Digivice's item scenarios, then natural spawning, then the other scenarios. */
    private static void endLevelTick(ServerLevel level) {
        CombatScenario.tickItemScenarios(level);
        WildSpawner.tick(level);
        // Headless combat rehearsals on a development server (DIGICUBE_SCENARIO); inert otherwise.
        CombatScenario.tick(level);
    }
}
