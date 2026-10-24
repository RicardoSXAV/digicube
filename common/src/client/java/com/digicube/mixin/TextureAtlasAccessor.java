package com.digicube.mixin;

import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * An atlas's animated sprites and the draw of their current frames, for a scene that holds them on one frame
 * ({@link com.digicube.client.scenes.AnimatedSprites}): the atlas keeps both private.
 */
@Mixin(TextureAtlas.class)
public interface TextureAtlasAccessor {

    @Accessor("animatedTexturesStates")
    java.util.List<SpriteContents.AnimationState> digicube$animatedTexturesStates();

    @Invoker("uploadAnimationFrames")
    void digicube$uploadAnimationFrames();
}
