package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.ClientModCheck;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Turns away the client {@link ClientModCheck} refuses, between NeoForge's channel negotiation and the configuration
 * itself, so that client is sent no registry and never gets near the world.
 *
 * <p>A NeoForge client is still answering the negotiation at that point. Closing on it with the answer unread resets
 * the connection, and the client shows a network error in place of the reason. So the server asks once more and
 * refuses on that pong: the answer comes before it, and nothing is left unread. {@code RegisterConfigurationTasksEvent}
 * cannot hold the configuration back; its tasks start as soon as it returns.
 */
@Mixin(ServerConfigurationPacketListenerImpl.class)
public abstract class MixinServerConfigurationClientCheck {

    /** Any number but NeoForge's own 0, whose pong starts the configuration. */
    @Unique private static final int DIGICUBE$LAST_PING = 0xD161CBE;

    @Inject(method = "runConfiguration", at = @At("HEAD"), cancellable = true, allow = 1)
    private void digicube$hold(CallbackInfo info) {
        ServerConfigurationPacketListener listener = (ServerConfigurationPacketListener) this;
        if (ClientModCheck.refusal(listener) == null) return;
        listener.send(new ClientboundPingPacket(DIGICUBE$LAST_PING));
        info.cancel();
    }

    @Inject(method = "handlePong", at = @At("HEAD"), cancellable = true, allow = 1)
    private void digicube$refuse(ServerboundPongPacket packet, CallbackInfo info) {
        if (packet.getId() != DIGICUBE$LAST_PING) return;
        ServerConfigurationPacketListener listener = (ServerConfigurationPacketListener) this;
        Component reason = ClientModCheck.refusal(listener);
        if (reason == null) return;
        listener.disconnect(reason);
        info.cancel();
    }
}
