package com.digicube.neoforge.platform;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.stats.Stat;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

/**
 * An unconnected mortal player for developer death scenarios. Ordinary stand-in factories use their own players.
 * Real death and its world effects remain active. Only the fixture's own outgoing packets are discarded.
 */
final class NeoForgeMortalStandIn extends ServerPlayer {
    NeoForgeMortalStandIn(ServerLevel level, GameProfile profile) {
        super(level.getServer(), level, profile, ClientInformation.createDefault());
        connection = new SilentPacketListener(this);
    }

    /**
     * NeoForge's fake-player marker, read only while the player is built: survival whatever the server's game mode, and
     * advancements that grant and save nothing, as Fabric API does for its {@code FakePlayer}. Damage and death never
     * read it.
     */
    @Override
    public boolean isFakePlayer() { return true; }

    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) { return false; }

    // Preserve the scenario stand-in's no-op body, options, statistics, mounting and UI behavior.
    @Override public void tick() {}
    @Override public void updateOptions(ClientInformation information) {}
    @Override public void awardStat(Stat<?> stat, int amount) {}
    @Override public void resetStat(Stat<?> stat) {}
    @Override public @Nullable PlayerTeam getTeam() { return null; }
    @Override public void startSleeping(BlockPos position) {}
    @Override public boolean startRiding(Entity vehicle, boolean force, boolean sendEvent) { return false; }
    @Override public void openTextEdit(SignBlockEntity sign, boolean front) {}
    @Override public OptionalInt openMenu(@Nullable MenuProvider provider) { return OptionalInt.empty(); }
    @Override public OptionalInt openMenu(@Nullable MenuProvider provider,
            @Nullable Consumer<RegistryFriendlyByteBuf> extraDataWriter) { return OptionalInt.empty(); }
    @Override public void openHorseInventory(AbstractHorse horse, Container container) {}

    // Real damage, death, PvP checks and the connection's death tail remain inherited.
    private static final class SilentPacketListener extends ServerGamePacketListenerImpl {
        private static final net.minecraft.network.Connection CONNECTION =
                new net.minecraft.network.Connection(PacketFlow.CLIENTBOUND);

        SilentPacketListener(ServerPlayer player) {
            super(player.level().getServer(), CONNECTION, player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        // The one-argument overload dispatches here; neither packet nor completion callback is delivered.
        @Override public void send(Packet<?> packet, @Nullable ChannelFutureListener listener) {}

        // No client handshake exists, so no custom payload channel is available.
        @Override public boolean hasChannel(Identifier payloadId) { return false; }
    }
}
