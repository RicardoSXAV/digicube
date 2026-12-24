package com.digicube.neoforge.platform;

import com.digicube.entity.CombatMarkStore;
import com.digicube.mode.DigiCubeMode;
import com.digicube.neoforge.bind.AttachmentBinding;
import com.digicube.neoforge.bind.EventPlayerBinding;
import com.digicube.neoforge.bind.EntityBinding;
import com.digicube.neoforge.bind.GameRuleBinding;
import com.digicube.neoforge.bind.LoaderBinding;
import com.digicube.neoforge.bind.ObjectBuilderBinding;
import com.digicube.party.PartyGlide;
import com.digicube.platform.services.IPlatformHelper;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRule;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Path;

/** NeoForge implementation of {@link IPlatformHelper}. Wired up via META-INF/services. */
public class NeoForgePlatformHelper implements IPlatformHelper {

    @Override
    public String getPlatformName() {
        return "NeoForge";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return LoaderBinding.isModLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return LoaderBinding.isDevelopmentEnvironment();
    }

    @Override
    public void registerEntityAttributes(EntityType<? extends LivingEntity> type, AttributeSupplier.Builder attributes) {
        ObjectBuilderBinding.registerDefaultAttributes(type, attributes);
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload.type())) PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection.hasChannel(type);
    }

    @Override
    public Path gameDirectory() {
        return LoaderBinding.gameDirectory();
    }

    @Override
    public Path configDirectory() {
        return LoaderBinding.configDirectory();
    }

    @Override
    public GameRule<DigiCubeMode> modeRule() {
        return GameRuleBinding.rule();
    }

    @Override
    public ServerPlayer standInPlayer(ServerLevel level, GameProfile profile) {
        return EntityBinding.standInPlayer(level, profile);
    }

    @Override
    public ServerPlayer standInPlayer(ServerLevel level) {
        return EntityBinding.standInPlayer(level);
    }

    @Override
    public ServerPlayer ridingStandInPlayer(ServerLevel level, GameProfile profile) {
        return new RidingPlayer(level, profile);
    }

    @Override
    public ServerPlayer mortalStandInPlayer(ServerLevel level, GameProfile profile) {
        // NeoForge's FakePlayer makes die() a no-op, so no fake player can stand in for the real player death the
        // Digivice checks stage; until a dedicated mortal player exists here, those checks fail loudly.
        throw new UnsupportedOperationException("NeoForge has no mortal stand-in player: its FakePlayer cannot die");
    }

    @Override
    public InteractionResult beforeItemUse(ServerPlayer player, Level level, InteractionHand hand) {
        // The callback the server's item use runs first, before vanilla's cooldown check, as Fabric's UseItemCallback.
        return EventPlayerBinding.useItem(player, level, hand);
    }

    @Override
    public CombatMarkStore combatMarks() {
        return AttachmentBinding.combatMarks();
    }

    @Override
    public PartyGlide.Catch glide(Player player) {
        return AttachmentBinding.glide(player);
    }

    @Override
    public void setGlide(ServerPlayer player, PartyGlide.Catch grip) {
        AttachmentBinding.setGlide(player, grip);
    }

    /**
     * NeoForge's fake player refuses every ride, as Fabric's does, so this one seats itself the way {@code rider_checks}
     * does, but only where the mount's own passenger rule ({@code canAddPassenger}) lets it: the rule under test decides.
     */
    private static final class RidingPlayer extends FakePlayer {
        RidingPlayer(ServerLevel level, GameProfile profile) { super(level, profile); }

        @Override
        public boolean startRiding(Entity vehicle, boolean force, boolean sendEvent) {
            try {
                var rule = Entity.class.getDeclaredMethod("canAddPassenger", Entity.class);
                rule.setAccessible(true);
                if (!force && !(boolean) rule.invoke(vehicle, this)) return false;
                var seat = Entity.class.getDeclaredField("vehicle");
                var riders = Entity.class.getDeclaredField("passengers");
                seat.setAccessible(true);
                riders.setAccessible(true);
                seat.set(this, vehicle);
                riders.set(vehicle, com.google.common.collect.ImmutableList.of(this));
                return true;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("cannot seat the fake rider", e);
            }
        }

        @Override
        public void stopRiding() {
            Entity vehicle = getVehicle();
            if (vehicle == null) return;
            try {
                var seat = Entity.class.getDeclaredField("vehicle");
                var riders = Entity.class.getDeclaredField("passengers");
                seat.setAccessible(true);
                riders.setAccessible(true);
                seat.set(this, null);
                riders.set(vehicle, com.google.common.collect.ImmutableList.of());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("cannot unseat the fake rider", e);
            }
        }
    }
}
