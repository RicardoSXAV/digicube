package com.digicube.fabric.digivice;

import com.digicube.digivice.DigiviceCursorPayload;
import com.digicube.digivice.Digivices;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Binds the Digivice's server hooks in {@link Digivices} to Fabric's events, in the order they run. */
public final class FabricDigivices {
    private FabricDigivices() {}
    public static void init() {
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            Digivices.beforeLivingDeath(entity);
            return true;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> Digivices.afterLivingDeath(entity));
        ServerPlayNetworking.registerGlobalReceiver(DigiviceCursorPayload.TYPE,
                (payload, context) -> context.server().execute(() -> DigiviceCursorPayload.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                server.execute(() -> Digivices.disconnect(server, handler.getPlayer())));
        ServerEntityEvents.ALLOW_LOAD.register((entity, level, reason, existing) -> Digivices.allowLoad(entity, level));
        ServerTickEvents.END_SERVER_TICK.register(Digivices::tick);
        ServerTickEvents.END_LEVEL_TICK.register(new com.digicube.fabric.dev.DigiviceScenario()::tick);
        ServerTickEvents.END_LEVEL_TICK.register(new com.digicube.fabric.dev.RecallScenario()::tick);
    }
}
