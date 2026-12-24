package com.digicube.fabric.client.render;

import com.digicube.fabric.client.model.NativeEffectModel;
import com.digicube.platform.ClientServices;
import com.digicube.platform.services.RenderDataKey;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/** Keeps the aimed partner's idle sprites in front of its blue rim. */
public final class IdleSprites {
    private static final RenderDataKey<SubmitNodeStorage> SPRITES = ClientServices.PLATFORM.renderDataKey();

    private IdleSprites() {}

    /** Allocate the render data key before the loader closes registration. */
    public static void prepare() {}

    static void keepVisible(NativeEffectModel model, String name, NativeEffectState effect, PoseStack pose, CameraRenderState camera) {
        var level = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState;
        if (level.cameraRenderState != camera || !level.shouldShowEntityOutlines || !model.showsSprite(effect.clip, effect.tick)) return;
        var sprites = new SubmitNodeStorage();
        TectonicWaveRenderer.submitEffect(model, name, effect, pose, sprites);
        SPRITES.set(level, sprites);
    }

    /** Stamp the same cutout onto the blurred outline, still testing against the world's depth. */
    public static void finish(GameRenderer game, RenderTarget outline) {
        var level = game.gameRenderState().levelRenderState;
        var sprites = SPRITES.get(level);
        if (sprites == null) return;
        SPRITES.set(level, null);
        var color = RenderSystem.outputColorTextureOverride;
        var depth = RenderSystem.outputDepthTextureOverride;
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        try {
            view.mul(level.cameraRenderState.viewRotationMatrix);
            RenderSystem.outputColorTextureOverride = outline.getColorTextureView();
            RenderSystem.outputDepthTextureOverride = game.mainRenderTarget().getDepthTextureView();
            game.featureRenderDispatcher().renderAllFeatures(sprites);
        } finally {
            view.popMatrix();
            RenderSystem.outputColorTextureOverride = color;
            RenderSystem.outputDepthTextureOverride = depth;
        }
    }
}
