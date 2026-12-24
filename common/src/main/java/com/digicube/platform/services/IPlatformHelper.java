package com.digicube.platform.services;

import com.digicube.entity.CombatMarkStore;
import com.digicube.mode.DigiCubeMode;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;

import java.nio.file.Path;

/**
 * Things every mod loader can do, but each does differently.
 *
 * <p>Common code calls these through {@link com.digicube.platform.Services#PLATFORM};
 * each loader module ships its own implementation. When you need something from
 * Fabric or NeoForge inside common code, add a method here rather than importing
 * the loader directly.
 */
public interface IPlatformHelper {

    /** Human readable name of the loader currently running, e.g. "Fabric". */
    String getPlatformName();

    /** @return true if a mod with the given id is installed. */
    boolean isModLoaded(String modId);

    /** @return true when running from a dev workspace rather than a shipped jar. */
    boolean isDevelopmentEnvironment();

    /** @return "development" or "production". */
    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }

    /**
     * Registers the default attributes (max health, speed, ...) of a living entity type.
     * Vanilla keeps these in an immutable map, so each loader exposes its own hook.
     */
    void registerEntityAttributes(EntityType<? extends LivingEntity> type, AttributeSupplier.Builder attributes);

    /**
     * Sends a custom payload to one player, if that client registered its channel. Each
     * loader owns the transport; common code only builds payload records.
     */
    void sendToPlayer(ServerPlayer player, CustomPacketPayload payload);

    /**
     * Whether that player's client registered the channel of {@code type}. Common code asks before it builds a
     * payload, so a player without the channel costs nothing; {@link #sendToPlayer} checks the same on its own.
     */
    boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type);

    /**
     * The directory the game runs in ({@code .minecraft}, or {@code fabric/runs/client} in a
     * dev run). The developer panel walks up from it to find the repository.
     */
    Path gameDirectory();

    /**
     * The directory the loader gives mods for their settings files; the client keeps
     * {@code digicube-client.properties} there.
     */
    Path configDirectory();

    /**
     * The world game rule {@code digicube:mode} that carries the DigiCube Mode from Create World into the new world
     * ({@link com.digicube.mode.DigiCubeModes}). Vanilla has no enum rules, so each loader builds it.
     */
    GameRule<DigiCubeMode> modeRule();

    /**
     * A stand-in player for headless scenarios: a server player in {@code level} with no client behind it (what is sent
     * to it goes nowhere), to stage what needs a player (a tamer, a rider) on a dedicated server. Each loader hands out its
     * own fake player, kept per level and profile: asking again with an equal profile while the first is still held gives
     * the same body.
     */
    ServerPlayer standInPlayer(ServerLevel level, GameProfile profile);

    /** As {@link #standInPlayer(ServerLevel, GameProfile)}, with the loader's default profile. */
    ServerPlayer standInPlayer(ServerLevel level);

    /** A new stand-in player whose riding and dismounting exercise the vehicle's passenger rule. */
    ServerPlayer ridingStandInPlayer(ServerLevel level, GameProfile profile);

    /** A new stand-in player that accepts damage, for real player-death and inventory lifecycle checks. */
    ServerPlayer mortalStandInPlayer(ServerLevel level, GameProfile profile);

    /** Invokes the loader's registered before-item-use callbacks and returns their result unchanged. */
    InteractionResult beforeItemUse(ServerPlayer player, Level level, InteractionHand hand);

    /**
     * Where every living entity keeps its combat marks' two readouts ({@link CombatMarkStore}): the loader's data
     * attachments, synced to the clients tracking the body. Vanilla's synced entity data is no place for them, since a
     * mod may not add it to a class it does not own.
     */
    CombatMarkStore combatMarks();

    /** Transient catch shared with the falling player and observers. Null releases both arms. */
    com.digicube.party.PartyGlide.Catch glide(net.minecraft.world.entity.player.Player player);
    void setGlide(ServerPlayer player, com.digicube.party.PartyGlide.Catch grip);
}
