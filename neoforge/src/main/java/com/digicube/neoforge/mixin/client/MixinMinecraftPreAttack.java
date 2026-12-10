package com.digicube.neoforge.mixin.client;

import com.digicube.neoforge.client.bind.EventClientPlayerBinding;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The attack key before vanilla handles it, at Fabric's {@code ClientPreAttackCallback} points: asked in
 * {@code handleKeybinds} before the first {@code isUsingItem} check while the key is held or has presses waiting, and
 * answered at the heads of {@code startAttack} and {@code continueAttack}. NeoForge's
 * {@code InputEvent.InteractionKeyMappingTriggered} fires later and cancels less.
 */
@Mixin(Minecraft.class)
public abstract class MixinMinecraftPreAttack {

    /** Whether a listener took this round's attack; kept until the next round, as Fabric keeps it. */
    @Unique
    private boolean digicube$attackCancelled;

    @Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
    private void digicube$preAttack(CallbackInfo info) {
        Minecraft minecraft = (Minecraft) (Object) this;
        KeyMapping attack = minecraft.options.keyAttack;
        int clicks = ((KeyMappingClicksAccessor) attack).digicube$clickCount();
        digicube$attackCancelled = (attack.isDown() || clicks != 0)
                && EventClientPlayerBinding.preAttack(minecraft, minecraft.player, clicks);
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void digicube$cancelStartAttack(CallbackInfoReturnable<Boolean> info) {
        if (digicube$attackCancelled) info.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void digicube$cancelContinueAttack(boolean down, CallbackInfo info) {
        if (!digicube$attackCancelled) return;
        Minecraft minecraft = (Minecraft) (Object) this;
        if (minecraft.gameMode != null) minecraft.gameMode.stopDestroyBlock();
        info.cancel();
    }
}
