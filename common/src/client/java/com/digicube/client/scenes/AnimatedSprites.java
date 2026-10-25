package com.digicube.client.scenes;

import com.digicube.mixin.SpriteAnimationStateAccessor;
import com.digicube.mixin.TextureAtlasAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;

/**
 * Animated sprites (water, lava, fire) held on their first frame. The game advances them once per frame that runs a
 * tick, from the moment it starts, so the frame a run reaches depends on how fast it loaded and drew: a scene that
 * shows one puts every animated sprite of every atlas back on its first frame after the level stopped stepping.
 * In the frozen level nothing advances them again until the next step.
 */
final class AnimatedSprites {

    private AnimatedSprites() {}

    /** Client thread: every atlas's animated sprites on their first frame, drawn into the atlas at once. */
    static void firstFrame(Minecraft minecraft) {
        minecraft.getAtlasManager().forEach((id, atlas) -> {
            TextureAtlasAccessor animated = (TextureAtlasAccessor) atlas;
            for (SpriteContents.AnimationState state : animated.digicube$animatedTexturesStates()) {
                SpriteAnimationStateAccessor sprite = (SpriteAnimationStateAccessor) state;
                sprite.digicube$setFrame(0);
                sprite.digicube$setSubFrame(0);
                sprite.digicube$setDirty(true);
            }
            animated.digicube$uploadAnimationFrames();
        });
    }
}
