package com.digicube.fabric.platform;

import com.digicube.entity.CombatMarkStore;
import com.digicube.party.PartyGlide;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.player.Player;
import com.digicube.fabric.mode.FabricModes;
import com.digicube.mode.DigiCubeMode;
import com.digicube.platform.services.IPlatformHelper;
import com.mojang.authlib.GameProfile;
import net.minecraft.world.level.gamerules.GameRule;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;

import java.nio.file.Path;

/** Fabric implementation of {@link IPlatformHelper}. Wired up via META-INF/services. */
public class FabricPlatformHelper implements IPlatformHelper {
    // Only the game initializer loads attachments. Standalone model tests also load the platform service.
    public static final class Glide {
        private Glide() {}
        public static void init() {}
        private static final AttachmentType<PartyGlide.Catch> TYPE = AttachmentRegistry.create(
            com.digicube.Constants.id("party_glide"), builder -> builder.syncWith(
                    StreamCodec.composite(ByteBufCodecs.VAR_INT, PartyGlide.Catch::entity,
                            ByteBufCodecs.VAR_LONG, PartyGlide.Catch::start,
                            Vec3.STREAM_CODEC, PartyGlide.Catch::origin,
                            ByteBufCodecs.FLOAT, PartyGlide.Catch::heading,
                            ByteBufCodecs.VAR_INT, PartyGlide.Catch::approach,
                            ByteBufCodecs.BOOL, PartyGlide.Catch::left, PartyGlide.Catch::new),
                    AttachmentSyncPredicate.all()));
    }

    @Override
    public PartyGlide.Catch glide(Player player) { return player.getAttached(Glide.TYPE); }

    @Override
    public void setGlide(ServerPlayer player, PartyGlide.Catch grip) { player.setAttached(Glide.TYPE, grip); }

    @Override
    public String getPlatformName() {
        return "Fabric";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    @Override
    public void registerEntityAttributes(EntityType<? extends LivingEntity> type, AttributeSupplier.Builder attributes) {
        FabricDefaultAttributeRegistry.register(type, attributes);
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (ServerPlayNetworking.canSend(player, payload.type())) ServerPlayNetworking.send(player, payload);
    }

    @Override
    public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return ServerPlayNetworking.canSend(player, type);
    }

    @Override
    public Path gameDirectory() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path configDirectory() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public GameRule<DigiCubeMode> modeRule() {
        return FabricModes.rule();
    }

    @Override
    public ServerPlayer standInPlayer(ServerLevel level, GameProfile profile) {
        return FakePlayer.get(level, profile);
    }

    @Override
    public ServerPlayer standInPlayer(ServerLevel level) {
        return FakePlayer.get(level);
    }

    @Override
    public ServerPlayer ridingStandInPlayer(ServerLevel level, GameProfile profile) {
        return new RidingPlayer(level, profile);
    }

    @Override
    public ServerPlayer mortalStandInPlayer(ServerLevel level, GameProfile profile) {
        return new MortalPlayer(level, profile);
    }

    @Override
    public InteractionResult beforeItemUse(ServerPlayer player, Level level, InteractionHand hand) {
        return UseItemCallback.EVENT.invoker().interact(player, level, hand);
    }

    @Override
    public CombatMarkStore combatMarks() {
        return FabricCombatMarkStore.INSTANCE;
    }

    /**
     * Fabric's fake player refuses every ride, so this one seats itself the way {@code rider_checks} does, but only
     * where the mount's own passenger rule ({@code canAddPassenger}) lets it: the rule under test decides.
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

    private static final class MortalPlayer extends FakePlayer {
        private MortalPlayer(ServerLevel level, GameProfile profile) { super(level, profile); }
        @Override public boolean isInvulnerableTo(ServerLevel level,net.minecraft.world.damagesource.DamageSource source) { return false; }
    }
}
