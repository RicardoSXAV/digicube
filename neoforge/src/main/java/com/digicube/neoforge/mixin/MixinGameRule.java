package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.GameRuleBinding;
import com.mojang.serialization.DataResult;
import net.minecraft.world.level.gamerules.GameRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The mode rule has no Brigadier argument for vanilla's parser to read a value with, so its values are read by their
 * enum names ({@link GameRuleBinding#deserialize}): the in-world Game Rules screen sends and receives them that way.
 */
@Mixin(GameRule.class)
public abstract class MixinGameRule {
    @Inject(method = "deserialize", at = @At("HEAD"), cancellable = true)
    private void digicube$deserializeMode(String value, CallbackInfoReturnable<DataResult<?>> result) {
        if (GameRuleBinding.isModeRule(this)) result.setReturnValue(GameRuleBinding.deserialize(value));
    }
}
