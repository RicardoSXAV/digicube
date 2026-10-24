package com.digicube.mixin;

import com.digicube.client.ClientScenarioRun;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An unattended client scenario ({@link ClientScenarioRun}) draws at most {@link ClientScenarioRun#FRAMES_PER_SECOND}
 * frames a second, whatever the options say, so the game it runs beside keeps the GPU and the CPU. The options file
 * is left as it is.
 */
@Mixin(FramerateLimitTracker.class)
public class MixinFramerateLimitTracker {

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void digicube$capScenarioRun(CallbackInfoReturnable<Integer> info) {
        if (ClientScenarioRun.active()) {
            info.setReturnValue(Math.min(info.getReturnValueI(), ClientScenarioRun.FRAMES_PER_SECOND));
        }
    }
}
