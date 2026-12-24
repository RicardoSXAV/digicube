package com.digicube.neoforge.mixin.client;

import com.digicube.neoforge.bind.EventPlayerBinding;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The client's entity use callback at Fabric's point, just before {@code startUseItem} interacts with the entity under
 * the crosshair: an answer other than {@code PASS} ends the use button's press, sending the interaction only when it
 * consumes the action and swinging for a client-side success. NeoForge's {@code EntityInteract} fires after the
 * packet is sent, and a failure there lets the press go on to the item and the other hand.
 */
@Mixin(Minecraft.class)
public abstract class MixinMinecraftUse {

    @Shadow public LocalPlayer player;

    @Inject(method = "startUseItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;interact("
                    + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;"
                    + "Lnet/minecraft/world/phys/EntityHitResult;Lnet/minecraft/world/InteractionHand;)"
                    + "Lnet/minecraft/world/InteractionResult;"),
            cancellable = true)
    private void digicube$useEntity(CallbackInfo info, @Local InteractionHand hand, @Local EntityHitResult hit,
                                    @Local Entity entity) {
        InteractionResult result = EventPlayerBinding.useEntity(player, player.level(), hand, entity, hit);
        if (result == InteractionResult.PASS) return;
        if (result.consumesAction()) {
            Vec3 location = hit.getLocation().subtract(entity.getX(), entity.getY(), entity.getZ());
            ((Minecraft) (Object) this).getConnection()
                    .send(new ServerboundInteractPacket(entity.getId(), hand, location, player.isShiftKeyDown()));
        }
        if (result instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.CLIENT) {
            player.swing(hand);
        }
        info.cancel();
    }
}
