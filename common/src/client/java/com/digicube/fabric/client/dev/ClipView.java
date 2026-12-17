package com.digicube.fabric.client.dev;

import com.digicube.dev.ClipViewer;
import com.digicube.fabric.client.model.NativeAnimationSet;
import com.digicube.fabric.client.model.NativeEffectModel;
import com.digicube.fabric.client.model.NativeGroundModel;
import com.digicube.fabric.client.render.DigimonRenderState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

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

    /** The viewed clip's own effect ({@code attack_effects}), on the clip's clock and hidden through its rests. */
    public static void effect(NativeGroundModel.AttackEffects effects, Map<String, NativeEffectModel> models, DigimonRenderState state) {
        String name = effects == null ? null : effects.clips().get(state.viewedClip);
        if (name == null) return;
        var model = models.get(effects.effect());
        float length = model.length(name);
        float tick = state.viewedTick % (model.loops(name) ? length : length + REST);
        if (tick >= length) return;
        var fx = state.attackEffect;
        fx.root = null;
        fx.clip = name;
        fx.tick = tick;
        fx.scale = state.modelScale;
        fx.offset = Vec3.ZERO;
        fx.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        fx.outlineColor = 0;
        fx.unshaded = effects.unshaded();
        fx.faceCamera = effects.faceCamera();
        state.attackEffectName = effects.effect();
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
