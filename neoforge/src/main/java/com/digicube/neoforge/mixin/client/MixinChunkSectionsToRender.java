package com.digicube.neoforge.mixin.client;

import com.digicube.neoforge.client.bind.ClientRenderingBinding;
import com.mojang.blaze3d.textures.GpuSampler;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The start of the main pass where Fabric's {@code LevelRenderEvents.START_MAIN} runs: before the opaque terrain, the
 * first of the two groups the level draws. NeoForge's nearest event, {@code AfterSky}, is posted only with a sky.
 */
@Mixin(ChunkSectionsToRender.class)
public abstract class MixinChunkSectionsToRender {

    @Inject(method = "renderGroup", at = @At("HEAD"))
    private void digicube$startMain(ChunkSectionLayerGroup group, GpuSampler sampler, CallbackInfo info) {
        if (group == ChunkSectionLayerGroup.OPAQUE) ClientRenderingBinding.startMain();
    }
}
