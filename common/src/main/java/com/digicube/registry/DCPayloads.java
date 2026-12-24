package com.digicube.registry;

import com.digicube.analyzer.AnalyzerDiscoveryPayload;
import com.digicube.dev.DevActionPayload;
import com.digicube.dev.DevStatePayload;
import com.digicube.digivice.DigiviceCursorPayload;
import com.digicube.digivice.DigiviceLocatorPayload;
import com.digicube.digivice.DigiviceRecallPayload;
import com.digicube.digivice.DigiviceRemovedPayload;
import com.digicube.entity.ai.AerialInputPayload;
import com.digicube.entity.WindFrame;
import com.digicube.mode.DigiCubeModePayload;
import com.digicube.party.PartyActionPayload;
import com.digicube.party.PartyHealthPayload;
import com.digicube.party.PartySnapshotPayload;
import com.digicube.scan.DigitamaUsePayload;
import com.digicube.scan.ScanToastPayload;
import com.digicube.starter.StarterChoicePayload;
import com.digicube.starter.StarterOfferPayload;
import com.digicube.starter.StarterResultPayload;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * Every custom payload DigiCube sends in play, by direction. Each loader registers exactly these types with these
 * codecs (its handlers stay with it), and the registry dump lists them, so a payload added here reaches every loader.
 */
public final class DCPayloads {

    /** A payload type and the codec that carries it. */
    public record Entry<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
                                                       StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {}

    /** Sent by the server to the client. */
    public static final List<Entry<?>> CLIENTBOUND = List.of(
            entry(DigiCubeModePayload.TYPE, DigiCubeModePayload.STREAM_CODEC),
            entry(DigiviceLocatorPayload.TYPE, DigiviceLocatorPayload.STREAM_CODEC),
            entry(DigiviceRemovedPayload.TYPE, DigiviceRemovedPayload.STREAM_CODEC),
            entry(DigiviceRecallPayload.TYPE, DigiviceRecallPayload.STREAM_CODEC),
            entry(PartySnapshotPayload.TYPE, PartySnapshotPayload.STREAM_CODEC),
            entry(PartyHealthPayload.TYPE, PartyHealthPayload.STREAM_CODEC),
            entry(AnalyzerDiscoveryPayload.TYPE, AnalyzerDiscoveryPayload.STREAM_CODEC),
            entry(ScanToastPayload.TYPE, ScanToastPayload.STREAM_CODEC),
            entry(DigitamaUsePayload.TYPE, DigitamaUsePayload.STREAM_CODEC),
            entry(StarterOfferPayload.TYPE, StarterOfferPayload.STREAM_CODEC),
            entry(StarterResultPayload.TYPE, StarterResultPayload.STREAM_CODEC),
            entry(WindFrame.TYPE, WindFrame.CODEC),
            entry(DevStatePayload.TYPE, DevStatePayload.STREAM_CODEC));

    /** Sent by the client to the server. */
    public static final List<Entry<?>> SERVERBOUND = List.of(
            entry(DigiviceCursorPayload.TYPE, DigiviceCursorPayload.STREAM_CODEC),
            entry(PartyActionPayload.TYPE, PartyActionPayload.STREAM_CODEC),
            entry(StarterChoicePayload.TYPE, StarterChoicePayload.STREAM_CODEC),
            entry(DevActionPayload.TYPE, DevActionPayload.STREAM_CODEC),
            entry(AerialInputPayload.TYPE, AerialInputPayload.STREAM_CODEC));

    private DCPayloads() {}

    private static <T extends CustomPacketPayload> Entry<T> entry(CustomPacketPayload.Type<T> type,
                                                                  StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        return new Entry<>(type, codec);
    }
}
