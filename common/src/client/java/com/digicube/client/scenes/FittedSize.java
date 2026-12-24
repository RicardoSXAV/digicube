package com.digicube.client.scenes;

import com.digicube.Constants;
import com.mojang.blaze3d.platform.NativeImage;

import java.util.function.Predicate;

/**
 * The size a scene draws its preview at. A preview is scaled by the body's hitbox, so wide wings or a hanging tail may
 * reach past the viewport: the scene is then drawn again a step smaller until all of the body shows. A body that fits
 * keeps its full size, and one that still does not fit at the smallest is left to the scene's own check, which fails it.
 */
final class FittedSize {

    private static final float STEP = 0.9F;
    /** The smallest size, as a share of the full one. */
    private static final float SMALLEST = 0.25F;

    private final float full;
    private float size;

    FittedSize(float full) {
        this.full = full;
        size = full;
    }

    float get() {
        return size;
    }

    boolean smaller() {
        return size < full;
    }

    /** Fits the scene {@code name} for as long as its check, {@code past}, finds the body past the viewport. */
    void fit(SceneContext context, String name, Predicate<NativeImage> past) {
        context.redrawWhile(image -> {
            if (past.test(image) && size * STEP >= full * SMALLEST) {
                size *= STEP;
                return true;
            }
            if (smaller()) Constants.LOG.info("[client-scenario] {} drawn at {} of its size", name, size / full);
            return false;
        });
    }
}
