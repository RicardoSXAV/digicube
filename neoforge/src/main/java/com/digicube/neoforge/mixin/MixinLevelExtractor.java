package com.digicube.neoforge.mixin;

import com.digicube.neoforge.client.bind.ClientRenderingBinding;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The end of level extraction where Fabric's {@code LevelExtractionEvents.END_EXTRACTION} runs: at the return of
 * {@code extract}, after the outline flag and the gizmos. NeoForge's {@code ExtractLevelRenderStateEvent} fires
 * before both.
 */
@Mixin(LevelExtractor.class)
public abstract class MixinLevelExtractor {

    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Shadow
    private ClientLevel level;

    @Inject(method = "extract(Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/Camera;F)V", at = @At("RETURN"))
    private void digicube$endExtraction(DeltaTracker deltaTracker, Camera camera, float deltaPartialTick,
                                        CallbackInfo info) {
        ClientRenderingBinding.endExtraction(level, levelRenderState, deltaTracker.getGameTimeDeltaPartialTick(false));
    }
}
