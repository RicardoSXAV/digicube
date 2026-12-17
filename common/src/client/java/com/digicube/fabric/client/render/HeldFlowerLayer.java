package com.digicube.fabric.client.render;

import com.digicube.fabric.client.model.NativeGroundModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * The flower a Digimon has borrowed: the very block, as large as it grows, standing on the model's {@code flower} part. The
 * server shows the spot it grows at empty meanwhile ({@code BorrowedFlowers}).
 */
final class HeldFlowerLayer extends RenderLayer<DigimonRenderState, EntityModel<DigimonRenderState>> {
    HeldFlowerLayer(RenderLayerParent<DigimonRenderState, EntityModel<DigimonRenderState>> parent) { super(parent); }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, DigimonRenderState state, float yRot, float xRot) {
        if (state.flower.isEmpty() || state.isInvisible || !(getParentModel() instanceof NativeGroundModel model) || model.definition().flower() == null) return;
        poseStack.pushPose();
        var part = model.root();
        part.translateAndRotate(poseStack);
        for (String name : model.definition().flower().path()) { part = part.getChild(name); part.translateAndRotate(poseStack); }
        float size = 1 / state.modelScale;
        // the model's frame has y down; a block's has it up, its foot in the middle of its floor
        poseStack.scale(-size, -size, size);
        poseStack.translate(-.5F, 0, -.5F);
        state.flower.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }
}
