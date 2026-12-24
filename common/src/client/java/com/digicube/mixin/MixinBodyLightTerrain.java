package com.digicube.mixin;

import com.digicube.fabric.client.render.BodyLights;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Terrain events bracket the draw but do not expose the pipeline used inside each layer. */
@Mixin(ChunkSectionsToRender.class)
public abstract class MixinBodyLightTerrain {
    @WrapOperation(method = "renderGroup", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderPass;setPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;)V"))
    private void digicube$lightTerrain(RenderPass pass, RenderPipeline pipeline, Operation<Void> draw) {
        var terrain = BodyLights.get().terrain();
        draw.call(pass, terrain == null ? pipeline : terrain.bind(pass, pipeline));
    }
}
