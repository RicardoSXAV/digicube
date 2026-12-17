package com.digicube.fabric.client.dev;

import com.digicube.dev.ClipViewer;
import com.digicube.fabric.client.model.NativeAnimationSet;
import com.digicube.fabric.client.render.DigimonRenderState;
import net.minecraft.nbt.CompoundTag;

/**
 * Client side of {@link ClipViewer}, for development: the one body being looked at and the clip it plays, over its gait. A
 * looping clip runs on; any other is played again after a rest, blended in and out as an attack's is.
 */
public final class ClipView {
    private static final float REST = 18, IN = 2, OUT = 3;
    private static int entity = -1;
    private static String clip = "";
    private static float since = -1;

    private ClipView() {}

    static void receive(CompoundTag tag) {
        entity = tag.getIntOr(ClipViewer.ENTITY, -1);
        clip = tag.getStringOr(ClipViewer.NAME, "");
        since = -1;
    }

    /** The clip {@code id} is asked to play, or null; its clock starts on the first frame that shows it. */
    public static void extract(int id, DigimonRenderState state) {
        state.viewedClip = id == entity && !clip.isEmpty() ? clip : null;
        if (state.viewedClip == null) return;
        if (since < 0) since = state.ageInTicks;
        state.viewedTick = state.ageInTicks - since;
    }

    /** The share of the pose the clip has now; its tick is left in {@code state.viewedTick}. */
    public static float weigh(NativeAnimationSet animations, DigimonRenderState state) {
        float length = animations.length(state.viewedClip);
        if (animations.loops(state.viewedClip)) return Math.clamp(state.viewedTick / IN, 0, 1);
        float tick = state.viewedTick % (length + REST);
        state.viewedTick = Math.min(tick, length);
        float weight = tick >= length ? 0 : Math.clamp(Math.min(tick / IN, (length - tick) / OUT), 0, 1);
        return weight * weight * (3 - 2 * weight);
    }
}
