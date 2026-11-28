package com.digicube.neoforge.platform;

import com.digicube.entity.CombatMarkStore;
import com.digicube.mode.DigiCubeMode;
import com.digicube.neoforge.bind.AttachmentBinding;
import com.digicube.neoforge.bind.GameRuleBinding;
import com.digicube.neoforge.bind.ObjectBuilderBinding;
import com.digicube.platform.services.IPlatformHelper;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRule;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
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
        return ModList.get().isLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLEnvironment.isProduction();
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
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path configDirectory() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public GameRule<DigiCubeMode> modeRule() {
        return GameRuleBinding.rule();
    }

    @Override
    public ServerPlayer standInPlayer(ServerLevel level, GameProfile profile) {
        return FakePlayerFactory.get(level, profile);
    }

    @Override
    public ServerPlayer standInPlayer(ServerLevel level) {
        return FakePlayerFactory.getMinecraft(level);
    }

    @Override
    public InteractionResult beforeItemUse(ServerPlayer player, Level level, InteractionHand hand) {
        // The event reads the level from the player; an uncancelled event answers null, Fabric's PASS.
        InteractionResult result = CommonHooks.onItemRightClick(player, hand);
        return result == null ? InteractionResult.PASS : result;
    }

    @Override
    public CombatMarkStore combatMarks() {
        return AttachmentBinding.combatMarks();
    }
}
