package com.digicube.neoforge.mixin;

import com.digicube.neoforge.client.bind.ClientRenderingBinding;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The level's submits where Fabric's {@code LevelRenderEvents.COLLECT_SUBMITS} runs them: at the return of
 * {@code submitFeatures}, after the gizmos and the outline clear, with that method's own pose stack. NeoForge's
 * {@code SubmitCustomGeometryEvent} fires before both.
 */
@Mixin(LevelRenderer.class)
public abstract class MixinLevelRenderer {

    @Inject(method = "submitFeatures(Lnet/minecraft/client/renderer/state/level/LevelRenderState;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Z)V", at = @At("RETURN"))
    private void digicube$collectSubmits(LevelRenderState levelRenderState, SubmitNodeCollector submitNodeCollector,
                                         boolean renderOutline, CallbackInfo info, @Local PoseStack poseStack) {
        ClientRenderingBinding.collectSubmits(levelRenderState, poseStack, submitNodeCollector);
    }
}
