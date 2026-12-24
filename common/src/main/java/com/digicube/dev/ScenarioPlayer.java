package com.digicube.dev;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The headless checks' own players: real server players in the server's player list with no client behind them, so
 * parties, the Digivice and wild Digimon treat them as anyone online. A loader's fake player
 * ({@code IPlatformHelper.standInPlayer}) is in no list. Every check that needs one joins and leaves through here.
 */
public final class ScenarioPlayer {
    private ScenarioPlayer() {}

    /** Joins at {@code at}; what the server sends goes nowhere. */
    public static ServerPlayer join(ServerLevel level, String name, Vec3 at) { return join(level, name, at, packet -> {}); }

    /** Joins at {@code at}; the packets, as the server sends them, go to {@code sent}. */
    public static ServerPlayer join(ServerLevel level, String name, Vec3 at, Consumer<Packet<?>> sent) {
        ServerPlayer player = create(level, name, sent);
        player.setPos(at.x, at.y, at.z);
        enter(level, player);
        return player;
    }

    /** A player in neither the list nor the world yet: what must be set before it is seen is set, then {@link #enter}. */
    public static ServerPlayer create(ServerLevel level, String name, Consumer<Packet<?>> sent) {
        MinecraftServer server = level.getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        ServerPlayer player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND) {
            @Override public void send(Packet<?> packet) { sent.accept(packet); }
            @Override public void send(Packet<?> packet, ChannelFutureListener listener) { sent.accept(packet); }
            @Override public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) { sent.accept(packet); }
            @Override public boolean isConnected() { return true; }
            @Override public void flushChannel() {}
        };
        new ServerGamePacketListenerImpl(server, connection, player, CommonListenerCookie.createInitial(profile, false)) {
            // Not vanilla's: NeoForge asks its listener whether the client knows a payload, and reads the network channel
            // this connection does not have. No client is there to know any.
            @SuppressWarnings("unused") public boolean hasChannel(Identifier payload) { return false; }
        };
        return player;
    }

    /** Puts a {@link #create created} player in the list and the world. */
    public static void enter(ServerLevel level, ServerPlayer player) {
        PlayerList list = level.getServer().getPlayerList();
        online(list).add(player);
        list.getPlayersByUUID().put(player.getUUID(), player);
        level.addNewPlayer(player);
    }

    /** Takes the player out again. Its party, where it has one, is put away first ({@code PartyManager.disconnect}). */
    public static void leave(ServerLevel level, ServerPlayer player) {
        PlayerList list = level.getServer().getPlayerList();
        online(list).remove(player);
        list.getPlayersByUUID().remove(player.getUUID());
        player.discard();
    }

    /** The list itself: {@code getPlayers} is a read-only view of it on NeoForge. */
    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> online(PlayerList list) {
        try {
            var players = PlayerList.class.getDeclaredField("players");
            players.setAccessible(true);
            return (List<ServerPlayer>) players.get(list);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot reach the server's player list", e);
        }
    }
}
