package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.NetworkingBinding;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A player joining at Fabric's point, where its {@code ServerPlayConnectionEvents.JOIN} fires: inside
 * {@code placeNewPlayer} as the abilities packet is built. NeoForge's {@code PlayerLoggedInEvent} ends that method,
 * after the player is in the player list and the level and its inventory menu is set up.
 */
@Mixin(PlayerList.class)
public abstract class MixinPlayerListJoin {

    @Shadow @Final private MinecraftServer server;

    @Inject(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundPlayerAbilitiesPacket;<init>(Lnet/minecraft/world/entity/player/Abilities;)V"), allow = 1)
    private void digicube$joined(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo info) {
        NetworkingBinding.joined(server, player);
    }
}
