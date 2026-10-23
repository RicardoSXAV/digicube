package com.digicube.fabric;

import com.digicube.registry.DCPayloads;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Registers every payload type in {@link DCPayloads} with Fabric, before any handler is bound to one. */
final class FabricPayloadTypes {

    private FabricPayloadTypes() {}

    static void register() {
        for (var entry : DCPayloads.CLIENTBOUND) clientbound(entry);
        for (var entry : DCPayloads.SERVERBOUND) serverbound(entry);
    }

    private static <T extends CustomPacketPayload> void clientbound(DCPayloads.Entry<T> entry) {
        PayloadTypeRegistry.clientboundPlay().register(entry.type(), entry.codec());
    }

    private static <T extends CustomPacketPayload> void serverbound(DCPayloads.Entry<T> entry) {
        PayloadTypeRegistry.serverboundPlay().register(entry.type(), entry.codec());
    }
}
