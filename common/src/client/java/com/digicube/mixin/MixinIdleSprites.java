package com.digicube.mixin;

import com.digicube.fabric.client.render.IdleSprites;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The main pass ends before the outline filter. Wait for the filter and the feature dispatcher to finish. */
@Mixin(LevelRenderer.class)
public abstract class MixinIdleSprites {
    @Shadow @Final private RenderTarget entityOutlineTarget;
    @Shadow @Final private GameRenderer gameRenderer;

    @Inject(method = "render", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;close()V"))
    private void digicube$finishIdleSprites(CallbackInfo ci) {
        IdleSprites.finish(gameRenderer, entityOutlineTarget);
    }
}
