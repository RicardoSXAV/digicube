package com.digicube.neoforge.bind;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.Objects;

/**
 * Fabric API {@code entity} on NeoForge: the fake players the headless scenarios stage, which
 * {@code NeoForgePlatformHelper} hands out where the Fabric helper calls {@code FakePlayer.get}.
 *
 * <p>NeoForge's fake player is Fabric's in what a scenario reads: a server player of the level that is never added to
 * it, Fabric's default profile, survival play, no advancement ever granted, no stat counted, no ride taken, no damage
 * from any source, and a connection that sends nothing and has no channel. It differs where no scenario looks: its
 * invulnerable flag, with vanilla's rule for a client that has not loaded (its connection never ticks), refuses the
 * damage that Fabric's own check refuses, so no mob ever takes it for an enemy, and its {@code die} does nothing; its
 * connection ignores teleports and dismount positions; and a body is kept until its level unloads where Fabric keeps it
 * only while held.
 */
public final class EntityBinding {

    private EntityBinding() {}

    /** Nothing to subscribe: NeoForge drops its fake players itself when their level unloads. */
    public static void init(IEventBus modBus) {
    }

    /** Fabric's {@code FakePlayer.get(level, profile)}: one fake player per level and profile, the same while held. */
    public static ServerPlayer standInPlayer(ServerLevel level, GameProfile profile) {
        Objects.requireNonNull(level, "Level may not be null.");
        Objects.requireNonNull(profile, "Game profile may not be null.");
        return FakePlayerFactory.get(level, profile);
    }

    /** Fabric's {@code FakePlayer.get(level)}: the default profile, {@code [Minecraft]} with Fabric's UUID. */
    public static ServerPlayer standInPlayer(ServerLevel level) {
        Objects.requireNonNull(level, "Level may not be null.");
        return FakePlayerFactory.getMinecraft(level);
    }
}
