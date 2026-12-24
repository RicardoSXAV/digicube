package com.digicube.mixin;

import com.digicube.entity.MovingBlockLight;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the ordinary light engine's section checks, opacity, propagation and removal. */
@Mixin(BlockLightEngine.class)
public abstract class MixinBlockLightEngine implements MovingBlockLight.Access {
    @Unique private MovingBlockLight digicube$moving;

    @Override public MovingBlockLight digicube$lights() {
        if (digicube$moving == null) digicube$moving = new MovingBlockLight();
        return digicube$moving;
    }

    /** No descriptor in the target: a loader's patched engine also passes the level and position to this one call. */
    @ModifyExpressionValue(method = "getEmission", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission"))
    private int digicube$emission(int original, long pos) {
        return digicube$moving == null ? original : digicube$moving.emission(pos, original);
    }
}
