package com.digicube.neoforge.client.bind;

import com.digicube.Constants;
import com.digicube.analyzer.AnalyzerDiscoveryPayload;
import com.digicube.dev.DevStatePayload;
import com.digicube.digivice.DigiviceLocatorPayload;
import com.digicube.digivice.DigiviceRecallPayload;
import com.digicube.digivice.DigiviceRemovedPayload;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.WindFrame;
import com.digicube.fabric.client.FlightFeel;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.digivice.DigitamaVisuals;
import com.digicube.fabric.client.digivice.DigiviceCursor;
import com.digicube.fabric.client.digivice.DigiviceLocator;
import com.digicube.fabric.client.digivice.RecallVisuals;
import com.digicube.fabric.client.digivice.ScanToast;
import com.digicube.fabric.client.evolution.EvolutionAudio;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.render.BreathAudio;
import com.digicube.fabric.client.render.ShotAudio;
import com.digicube.fabric.client.render.SpinAudio;
import com.digicube.fabric.client.render.WindCurrent;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.mode.DigiCubeModePayload;
import com.digicube.party.PartyHealthPayload;
import com.digicube.party.PartySnapshotPayload;
import com.digicube.platform.Services;
import com.digicube.scan.DigitamaUsePayload;
import com.digicube.scan.ScanToastPayload;
import com.digicube.starter.StarterOfferPayload;
import com.digicube.starter.StarterResultPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.registration.HandlerThread;

import java.util.function.BiConsumer;

/**
 * Fabric API {@code client.networking.v1} on NeoForge: the client's receivers, sends to the server, and joining and
 * leaving a server. Sends are {@code NeoForgeClientPlatformHelper}'s; the payload types the receivers need are
 * declared by {@link com.digicube.neoforge.bind.NetworkingBinding} on both sides.
 */
public final class ClientNetworkingBinding {

    private ClientNetworkingBinding() {}

    public static void init(IEventBus modBus, EvolutionAudio evolutionAudio, BreathAudio breathAudio, PartyClient party,
                            StarterClient starter, DigiviceLocator locator, DevClient dev, ShotAudio shotAudio) {
        // The developer panel's receiver and cleanup exist only in development, as on Fabric.
        boolean development = Services.PLATFORM.isDevelopmentEnvironment();
        modBus.addListener(RegisterClientPayloadHandlersEvent.class, event -> {
            receiver(event, WindFrame.TYPE, (client, frame) -> {
                if (client.level != null && client.level.getEntity(frame.entity()) instanceof DigimonEntity body) {
                    body.receiveWind(frame);
                    WindCurrent.particles(body, frame);
                }
            });
            receiver(event, PartySnapshotPayload.TYPE, party::receiveSnapshot);
            receiver(event, PartyHealthPayload.TYPE, party::receiveHealth);
            receiver(event, AnalyzerDiscoveryPayload.TYPE, party::discovered);
            receiver(event, ScanToastPayload.TYPE, ScanToast::show);
            receiver(event, DigiCubeModePayload.TYPE, (client, payload) -> party.receiveMode(payload));
            receiver(event, StarterOfferPayload.TYPE, (client, payload) -> starter.offer(payload));
            receiver(event, StarterResultPayload.TYPE, starter::receive);
            receiver(event, DigiviceLocatorPayload.TYPE, (client, payload) -> locator.accept(payload));
            receiver(event, DigiviceRemovedPayload.TYPE, (client, payload) -> locator.remove(payload));
            receiver(event, DigiviceRecallPayload.TYPE, RecallVisuals::begin);
            receiver(event, DigitamaUsePayload.TYPE, DigitamaVisuals::begin);
            // NeoForge wants a handler for every declared clientbound type, and its channel exists in production
            // too, where Fabric's client has no receiver (so no server sends one): outside development it is dropped.
            if (development) receiver(event, DevStatePayload.TYPE, (client, payload) -> dev.receive(payload));
            else event.register(DevStatePayload.TYPE, HandlerThread.NETWORK, (payload, context) -> {});
        });
        // Fabric's JOIN runs when the login packet is handled; LoggingIn fires inside that same handling, with no tick
        // in between.
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> DigiviceCursor.joined());
        // Fabric's DISCONNECT listeners, in their registration order. LoggingOut fires on the client thread inside
        // Minecraft.disconnect, and on each call of it; every one of these only clears, so a repeat changes nothing.
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            Minecraft client = Minecraft.getInstance();
            evolutionAudio.clear(client);
            breathAudio.clear(client);
            party.clear();
            starter.clear();
            locator.clear();
            client.execute(RecallVisuals::clear);
            client.execute(DigitamaVisuals::clear);
            if (development) dev.clear();
            FlightFeel.clear(client);
            shotAudio.clear(client);
            SpinAudio.clear(client);
        });
    }

    /**
     * Delivers a payload as Fabric does: one read on the network thread queues the packet itself, with the listener
     * that read it, on the client's packet processor, which drops it once that listener stops accepting packets and
     * reports its failures; there the receiver runs through {@code client.execute}, as every Fabric receiver of
     * DigiCube's does, and a failure is logged with its channel and rethrown.
     */
    private static <T extends CustomPacketPayload> void receiver(RegisterClientPayloadHandlersEvent event,
                                                                 CustomPacketPayload.Type<T> type,
                                                                 BiConsumer<Minecraft, T> receiver) {
        event.register(type, HandlerThread.NETWORK, (payload, context) -> {
            Minecraft client = Minecraft.getInstance();
            if (!client.packetProcessor().isSameThread()) {
                client.packetProcessor().scheduleIfPossible((ClientCommonPacketListener) context.listener(),
                        new ClientboundCustomPayloadPacket(payload));
                return;
            }
            try {
                client.execute(() -> receiver.accept(client, payload));
            } catch (Throwable failure) {
                Constants.LOG.error("Encountered exception while handling in channel with name \"{}\"", type.id(), failure);
                throw failure;
            }
        });
    }
}
