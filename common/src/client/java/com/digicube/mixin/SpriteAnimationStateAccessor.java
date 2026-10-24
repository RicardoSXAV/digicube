package com.digicube.mixin;

import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Where an animated sprite is in its loop, for a scene that holds it on one frame
 * ({@link com.digicube.client.scenes.AnimatedSprites}): vanilla only ever advances it.
 */
@Mixin(SpriteContents.AnimationState.class)
public interface SpriteAnimationStateAccessor {

    @Accessor("frame")
    void digicube$setFrame(int frame);

    @Accessor("subFrame")
    void digicube$setSubFrame(int subFrame);

    @Accessor("isDirty")
    void digicube$setDirty(boolean dirty);
}
