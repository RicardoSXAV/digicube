package com.digicube.fabric.party;

import com.digicube.party.PartyActionPayload;
import com.digicube.party.PartyManager;
import com.digicube.party.PartyNetworking;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Fabric event and transport subscriptions for shared party behavior. */
public final class FabricPartyNetworking {
    private FabricPartyNetworking() {}

    public static void init() {
        ServerPlayNetworking.registerGlobalReceiver(PartyActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> PartyNetworking.handle(context.player(), payload)));
        UseItemCallback.EVENT.register((player, level, hand) -> PartyNetworking.use(player, hand));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> PartyNetworking.use(player, hand));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> PartyNetworking.use(player, hand));
        ServerEntityEvents.ALLOW_LOAD.register((entity, level, reason, existing) -> PartyManager.allowLoad(entity, level));
        ServerEntityEvents.ENTITY_LOAD.register(PartyManager::loaded);
        ServerEntityEvents.ENTITY_UNLOAD.register(PartyManager::unloaded);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> PartyNetworking.join(handler.player));
        // Not DISCONNECT: a lost line fires that on the network thread, while the server ticks the partners.
        ServerPlayerEvents.LEAVE.register(PartyNetworking::disconnect);
        ServerTickEvents.END_SERVER_TICK.register(PartyNetworking::tick);
    }
}
