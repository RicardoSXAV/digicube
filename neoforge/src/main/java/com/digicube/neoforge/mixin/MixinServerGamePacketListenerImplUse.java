package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.EventPlayerBinding;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The server's entity use callback at Fabric's point in {@code handleInteract}, where the used hand's item is read: an
 * answer other than {@code PASS} drops the packet, so no interaction, criterion or swing follows. NeoForge's
 * {@code EntityInteract} fires inside {@code interactOn}, after which a success still triggers both.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MixinServerGamePacketListenerImplUse {

    @Shadow public ServerPlayer player;

    @Inject(method = "handleInteract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;"
                    + "getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"),
            cancellable = true)
    private void digicube$useEntity(ServerboundInteractPacket packet, CallbackInfo info, @Local Entity target) {
        EntityHitResult hit = new EntityHitResult(target,
                packet.location().add(target.getX(), target.getY(), target.getZ()));
        InteractionResult result = EventPlayerBinding.useEntity(player, player.level(), packet.hand(), target, hit);
        if (result != InteractionResult.PASS) info.cancel();
    }
}
