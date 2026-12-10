package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.EntityEventBinding;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A player's death at Fabric's {@code AFTER_DEATH} point ({@link EntityEventBinding}): the end of
 * {@code ServerPlayer.die}, after the drops. The tail is the final return only, so a death a {@code LivingDeathEvent}
 * listener cancels at the head never reaches it.
 */
@Mixin(ServerPlayer.class)
public abstract class MixinServerPlayerDeath {

    @Inject(method = "die(Lnet/minecraft/world/damagesource/DamageSource;)V", at = @At("TAIL"))
    private void digicube$afterDeath(DamageSource source, CallbackInfo info) {
        EntityEventBinding.afterDeath((ServerPlayer) (Object) this, source);
    }
}
