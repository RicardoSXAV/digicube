package com.digicube.fabric.mixin;

import com.digicube.fabric.client.render.EntityRenderHooks;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric has no entity-state extraction callback; carry rider and living status data here. */
@Mixin(EntityRenderer.class)
public class MixinEntityRenderer {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void digicube$extractRider(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        EntityRenderHooks.extract(entity, state, partialTick);
    }
}
