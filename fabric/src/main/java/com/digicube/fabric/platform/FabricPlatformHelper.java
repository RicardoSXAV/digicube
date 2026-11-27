package com.digicube.fabric.platform;

import com.digicube.entity.CombatMarkStore;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;

import java.nio.file.Path;

/** Fabric implementation of {@link IPlatformHelper}. Wired up via META-INF/services. */
public class FabricPlatformHelper implements IPlatformHelper {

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
    public InteractionResult beforeItemUse(ServerPlayer player, Level level, InteractionHand hand) {
        return UseItemCallback.EVENT.invoker().interact(player, level, hand);
    }

    @Override
    public CombatMarkStore combatMarks() {
        return FabricCombatMarkStore.INSTANCE;
    }
}
