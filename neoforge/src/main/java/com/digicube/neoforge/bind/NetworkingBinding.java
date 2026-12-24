package com.digicube.neoforge.bind;

import com.digicube.Constants;
import com.digicube.dev.DevActionPayload;
import com.digicube.dev.DevPanel;
import com.digicube.digivice.DigiviceCursorPayload;
import com.digicube.digivice.Digivices;
import com.digicube.entity.ai.AerialInputPayload;
import com.digicube.mode.DigiCubeModes;
import com.digicube.party.PartyActionPayload;
import com.digicube.party.PartyNetworking;
import com.digicube.registry.DCPayloads;
import com.digicube.starter.StarterChoicePayload;
import com.digicube.starter.StarterFlow;
import net.minecraft.network.protocol.common.ServerCommonPacketListener;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.HashMap;
import java.util.Map;

/**
 * Fabric API {@code networking.v1} on NeoForge: payload types, the server's receivers and sends, and players
 * joining and leaving. Sends are {@code NeoForgePlatformHelper}'s; joining and leaving reach {@link #joined} and
 * {@link #disconnected} from {@code MixinPlayerListJoin} and {@code MixinConnectionDisconnect}, at Fabric's points.
 */
public final class NetworkingBinding {

    /** DigiCube's payload version; NeoForge refuses a NeoForge peer whose version differs. */
    private static final String VERSION = "1";

    private NetworkingBinding() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, NetworkingBinding::registerPayloads);
        // Not from disconnected: the network thread would run a task for a stopped server itself.
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) Digivices.disconnect(player.level().getServer(), player);
        });
    }

    /** The one registration of DigiCube's payload types, on both sides. */
    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // Optional channels, as on Fabric: a peer without them still connects, and every send checks for the channel.
        PayloadRegistrar registrar = event.registrar(VERSION).optional();
        for (var entry : DCPayloads.CLIENTBOUND) clientbound(registrar, entry);
        // A receiver runs where the payload is read, the network thread, and carries it to the server thread itself.
        PayloadRegistrar serverbound = registrar.executesOn(HandlerThread.NETWORK);
        Map<CustomPacketPayload.Type<?>, Receiver<?>> receivers = receivers();
        for (var entry : DCPayloads.SERVERBOUND) serverbound(serverbound, entry, receivers.remove(entry.type()));
        if (!receivers.isEmpty()) throw new IllegalStateException("Server receivers for payloads outside DCPayloads: " + receivers.keySet());
    }

    /** A type the server sends; its receiver is the client binding's, which only the client loads. */
    private static <T extends CustomPacketPayload> void clientbound(PayloadRegistrar registrar, DCPayloads.Entry<T> entry) {
        registrar.playToClient(entry.type(), entry.codec());
    }

    /** What a Fabric server receiver of DigiCube's runs on the server thread. */
    @FunctionalInterface
    private interface Receiver<T extends CustomPacketPayload> {
        void receive(MinecraftServer server, ServerPlayer player, T payload);
    }

    /** Fabric's server receivers, by payload type, in the order the Fabric entry point binds them. */
    private static Map<CustomPacketPayload.Type<?>, Receiver<?>> receivers() {
        Map<CustomPacketPayload.Type<?>, Receiver<?>> receivers = new HashMap<>();
        put(receivers, DigiviceCursorPayload.TYPE, (server, player, payload) -> DigiviceCursorPayload.handle(player, payload));
        put(receivers, PartyActionPayload.TYPE, (server, player, payload) -> PartyNetworking.handle(player, payload));
        put(receivers, StarterChoicePayload.TYPE, StarterFlow::handle);
        put(receivers, DevActionPayload.TYPE, DevPanel::handle);
        put(receivers, AerialInputPayload.TYPE, (server, player, payload) -> AerialInputPayload.handle(player, payload));
        return receivers;
    }

    private static <T extends CustomPacketPayload> void put(Map<CustomPacketPayload.Type<?>, Receiver<?>> receivers,
                                                            CustomPacketPayload.Type<T> type, Receiver<T> receiver) {
        if (receivers.put(type, receiver) != null) throw new IllegalStateException("Two server receivers for " + type.id());
    }

    /** A type the client sends, with its receiver; a type without one fails here rather than go unbound. */
    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void serverbound(PayloadRegistrar registrar, DCPayloads.Entry<T> entry,
                                                                    Receiver<?> found) {
        if (found == null) throw new IllegalStateException("No server receiver for " + entry.type().id());
        Receiver<T> receiver = (Receiver<T>) found;
        registrar.playToServer(entry.type(), entry.codec(), (payload, context) -> receive(entry.type(), receiver, payload, context));
    }

    /**
     * Delivers a payload as Fabric does: the read on the network thread queues the packet itself, with the listener
     * that read it, on the server's packet processor, which drops it once that listener stops accepting packets and
     * reports its failures; there the receiver runs through {@code server.execute}, as every Fabric receiver of
     * DigiCube's does, and a failure is logged with its channel and rethrown.
     */
    private static <T extends CustomPacketPayload> void receive(CustomPacketPayload.Type<T> type, Receiver<T> receiver,
                                                                T payload, IPayloadContext context) {
        ServerCommonPacketListener listener = (ServerCommonPacketListener) context.listener();
        if (!listener.getPacketProcessor().isSameThread()) {
            listener.getPacketProcessor().scheduleIfPossible(listener, new ServerboundCustomPayloadPacket(payload));
            return;
        }
        try {
            MinecraftServer server = ((ServerPlayer) context.player()).level().getServer();
            server.execute(() -> receiver.receive(server, (ServerPlayer) context.player(), payload));
        } catch (Throwable failure) {
            Constants.LOG.error("Encountered exception while handling in channel with name \"{}\"", type.id(), failure);
            throw failure;
        }
    }

    /**
     * Fabric's JOIN listeners, in their order. {@code MixinPlayerListJoin} calls this inside
     * {@code PlayerList.placeNewPlayer} as the abilities packet is built, where Fabric fires JOIN: after the login and
     * difficulty packets, before the player is in the player list or the level and before its inventory menu is set
     * up ({@code PlayerLoggedInEvent} comes after all of them).
     */
    public static void joined(MinecraftServer server, ServerPlayer player) {
        DigiCubeModes.joined(server, player);
        PartyNetworking.join(player);
        StarterFlow.offer(server, player, false);
    }

    /**
     * Fabric's DISCONNECT listeners, in their order. {@code MixinConnectionDisconnect} calls this once per game
     * listener, from whichever comes first, as Fabric does: the channel going inactive (the network thread) or the
     * connection handling its disconnection (the server thread), both before the player leaves the game
     * ({@code PlayerLoggedOutEvent}, Fabric's {@code LEAVE}, comes after the "left the game" message).
     */
    public static void disconnected(ServerGamePacketListenerImpl listener) {
        MinecraftServer server = listener.player.level().getServer();
        PartyNetworking.disconnect(listener.player);
        StarterFlow.disconnect(server, listener.player);
    }
}
