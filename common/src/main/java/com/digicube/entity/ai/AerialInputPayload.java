package com.digicube.entity.ai;

import com.digicube.Constants;
import com.digicube.entity.DigimonEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Extra jump/menu state; vanilla transports axes and view direction.
 * @param entityId controlling player's mounted entity
 * @param buttons validated control bits (AerialInput.bits)
 */
public record AerialInputPayload(int entityId, int buttons) implements CustomPacketPayload {
    /** Serverbound aerial input channel. */
    public static final Type<AerialInputPayload> TYPE=new Type<>(Constants.id("aerial_input"));
    /** Compact entity and input encoding. */
    public static final StreamCodec<RegistryFriendlyByteBuf,AerialInputPayload> STREAM_CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,AerialInputPayload::entityId,ByteBufCodecs.VAR_INT,AerialInputPayload::buttons,AerialInputPayload::new);
    @Override public Type<AerialInputPayload> type() { return TYPE; }

    /** On the server thread: aerial controls are accepted only from the creature's controlling owner. */
    public static void handle(ServerPlayer player, AerialInputPayload payload) {
        if (payload.buttons()<0 || payload.buttons()>AerialInput.MAX_BITS) return;
        if (player.getVehicle() instanceof DigimonEntity mount && mount.getId()==payload.entityId()
                && mount.getControllingPassenger()==player && mount.aerialMount()!=null) {
            mount.aerialRiding().accept(AerialInput.fromBits(payload.buttons()));
        }
    }
}
