package com.digicube.fabric.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;

import static com.digicube.fabric.client.render.GlowRods.mix;
import static com.digicube.fabric.client.render.GlowRods.next;
import static com.digicube.fabric.client.render.GlowRods.unit;

/**
 * A shocked body's crackle: short arcs jumping between points round its outline, in the ball's colours ({@link ShockBall}),
 * dealt again several times a tick and thinning away over {@link #TICKS} ticks.
 */
public final class ShockCrackle {
    private ShockCrackle() {}

    /** Ticks a shocked body crackles. */
    public static final int TICKS = 12;
    /** A shocked body as drawn this frame: ticks since the shock, and a seed of its own. */
    public record Shocked(float age, int seed) {}

    /** Draws a shocked body's crackle about its feet ({@code pose} as the dispatcher placed the body). */
    public static void submit(EntityRenderState state, Shocked shocked, PoseStack pose, SubmitNodeCollector collector) {
        float w = state.boundingBoxWidth, h = state.boundingBoxHeight;
        float fade = Mth.clamp((TICKS - shocked.age()) / 4F, 0, 1);
        int arcs = Mth.clamp(Math.round(3 + 1.5F * (w + h)), 4, 9);
        var rods = new GlowRods();
        for (int i = 0; i < arcs; i++) {
            long rng = mix(shocked.seed(), i, (int) (shocked.age() * 2.5F));
            float[] a = onOutline(w, h, rng), b;
            rng = next(next(next(next(rng))));
            // the far end a short jump away, still on the outline
            b = onOutline(w, h, rng);
            float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], l = Mth.sqrt(dx * dx + dy * dy + dz * dz), most = .5F + .25F * (w + h) * .5F;
            if (l > most) { b[0] = a[0] + dx / l * most; b[1] = a[1] + dy / l * most; b[2] = a[2] + dz / l * most; }
            rng = rods.bolt(a[0], a[1], a[2], b[0], b[1], b[2], .05F * fade, ShockBall.CORE, .14F, .16F, rng, 1, ShockBall.MINT);
            rods.bolt(a[0], a[1], a[2], b[0], b[1], b[2], .028F * fade, ShockBall.MAGENTA, .18F, .16F, rng, 0, 0);
        }
        rods.submit(pose, collector);
    }

    /** A point just outside a body of that width and height (from its feet), its sides more than its top. */
    private static float[] onOutline(float w, float h, long rng) {
        rng = next(rng); float side = unit(rng);
        rng = next(rng); float u = unit(rng);
        rng = next(rng); float y = (unit(rng) * .5F + .5F) * h;
        float half = w * .55F;
        if (side < -.5F) return new float[]{-half, y, u * half};
        if (side < 0) return new float[]{half, y, u * half};
        if (side < .5F) return new float[]{u * half, y, -half};
        return new float[]{u * half, y, half};
    }
}
