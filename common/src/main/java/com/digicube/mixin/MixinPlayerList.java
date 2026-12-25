package com.digicube.mixin;

import com.digicube.party.PartyNetworking;
import com.digicube.starter.StarterFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * A stopping server says goodbye to its players without removing those whose line is still open, so no loader's leaving
 * event comes for them. They leave here, on the server thread: after the players are saved, before the worlds are.
 */
@Mixin(PlayerList.class)
public abstract class MixinPlayerList {
    @Shadow public abstract List<ServerPlayer> getPlayers();
    @Shadow public abstract MinecraftServer getServer();
    @Shadow protected abstract void save(ServerPlayer player);

    @Inject(method = "removeAll", at = @At("HEAD"))
    private void digicube$stopping(CallbackInfo info) {
        for (ServerPlayer player : List.copyOf(getPlayers())) {
            boolean riding = player.isPassenger();
            PartyNetworking.disconnect(player);
            StarterFlow.disconnect(getServer(), player);
            // Saved in the saddle a moment ago; without its mount the player would come back in mid-air.
            if (riding && !player.isPassenger()) save(player);
        }
    }
}
