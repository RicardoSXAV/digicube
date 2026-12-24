package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.NetworkingBinding;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicReference;

/**
 * A player's connection closing at Fabric's points, where its {@code ServerPlayConnectionEvents.DISCONNECT} fires: at
 * the head of {@code channelInactive} (the network thread) and in {@code handleDisconnection} just before the listener
 * hears of it (the server thread), once per game listener, whichever comes first. NeoForge's
 * {@code PlayerLoggedOutEvent} fires later, on the server thread, after the "left the game" message.
 */
@Mixin(Connection.class)
public abstract class MixinConnectionDisconnect {

    @Shadow private PacketListener packetListener;

    /** The game listener whose disconnect already ran. */
    @Unique private final AtomicReference<ServerGamePacketListenerImpl> digicube$disconnected = new AtomicReference<>();

    @Inject(method = "channelInactive", at = @At("HEAD"), allow = 1)
    private void digicube$channelInactive(ChannelHandlerContext context, CallbackInfo info) {
        digicube$disconnect();
    }

    @Inject(method = "handleDisconnection", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/PacketListener;onDisconnect(Lnet/minecraft/network/DisconnectionDetails;)V"), allow = 1)
    private void digicube$handleDisconnection(CallbackInfo info) {
        digicube$disconnect();
    }

    @Unique
    private void digicube$disconnect() {
        if (packetListener instanceof ServerGamePacketListenerImpl listener && digicube$disconnected.getAndSet(listener) != listener)
            NetworkingBinding.disconnected(listener);
    }
}
