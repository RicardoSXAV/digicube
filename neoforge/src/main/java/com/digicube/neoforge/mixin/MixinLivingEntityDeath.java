package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.EntityEventBinding;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A living entity's death at Fabric's {@code ServerLivingEntityEvents} points ({@link EntityEventBinding}): before
 * it dies, at {@code hurtServer}'s second {@code isDeadOrDying()}, the lethal check that comes before the totem of
 * undying; after it died, at the death broadcast of {@code die}, which only a server level reaches. A player's
 * {@code die} is {@code ServerPlayer}'s own ({@code MixinServerPlayerDeath}).
 */
@Mixin(LivingEntity.class)
public abstract class MixinLivingEntityDeath {

    /** Asked only when the entity is dead or dying, as on Fabric, with the damage as {@code hurtServer} has it there. */
    @ModifyExpressionValue(
            method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isDeadOrDying()Z", ordinal = 1))
    private boolean digicube$allowDeath(boolean dying, @Local(argsOnly = true) DamageSource source,
                                        @Local(argsOnly = true) float damage) {
        return dying && EntityEventBinding.allowDeath((LivingEntity) (Object) this, source, damage);
    }

    @Inject(method = "die(Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;broadcastEntityEvent(Lnet/minecraft/world/entity/Entity;B)V"))
    private void digicube$afterDeath(DamageSource source, CallbackInfo info) {
        EntityEventBinding.afterDeath((LivingEntity) (Object) this, source);
    }
}
