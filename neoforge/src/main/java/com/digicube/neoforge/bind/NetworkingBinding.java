package com.digicube.neoforge.bind;

import com.digicube.registry.DCPayloads;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Fabric API {@code networking.v1} on NeoForge: payload types, the server's receivers and sends, and players
 * joining and leaving.
 */
public final class NetworkingBinding {

    /** DigiCube's payload version; NeoForge refuses a NeoForge peer whose version differs. */
    private static final String VERSION = "1";

    private NetworkingBinding() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, NetworkingBinding::registerPayloads);
    }

    /** The one registration of DigiCube's payload types, on both sides. */
    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // Optional channels, as on Fabric: a peer without them still connects, and every send checks for the channel.
        PayloadRegistrar registrar = event.registrar(VERSION).optional();
        for (var entry : DCPayloads.CLIENTBOUND) clientbound(registrar, entry);
    }

    /** A type the server sends; its receiver is the client binding's, which only the client loads. */
    private static <T extends CustomPacketPayload> void clientbound(PayloadRegistrar registrar, DCPayloads.Entry<T> entry) {
        registrar.playToClient(entry.type(), entry.codec());
    }
}
