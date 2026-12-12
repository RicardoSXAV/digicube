package com.digicube.mixin;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Lightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Restores the live light texture after a scene capture; the public getter exposes only its view. */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {

    @Accessor("lightmap")
    Lightmap digicube$lightmap();
}
