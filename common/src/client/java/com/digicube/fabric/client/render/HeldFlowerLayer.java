package com.digicube.fabric.client.render;

import com.digicube.fabric.client.model.NativeGroundModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The flower a Digimon has borrowed: the very block, as large as it grows, standing on the model's {@code flower} part. The
 * server shows the spot it grows at empty meanwhile ({@code BorrowedFlowers}).
 *
 * <p>Turned about its stem so that, standing on the spot it grows at, its leaves cross just as they do in the ground: it
 * leaves the ground and goes back into it with no turn. Lit as it was in the ground: a flower's faces take no shading by their facing there, only the light where it stands,
 * so each face here gets an upward normal, which the entity's lights leave at full strength, and the body's light.
 */
final class HeldFlowerLayer extends RenderLayer<DigimonRenderState, EntityModel<DigimonRenderState>> {
    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private final RandomSource random = RandomSource.create();
    private final List<BlockStateModelPart> parts = new ArrayList<>();

    HeldFlowerLayer(RenderLayerParent<DigimonRenderState, EntityModel<DigimonRenderState>> parent) { super(parent); }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, DigimonRenderState state, float yRot, float xRot) {
        if (state.flower == null || state.isInvisible || !(getParentModel() instanceof NativeGroundModel model) || model.definition().flower() == null) return;
        poseStack.pushPose();
        var part = model.root();
        part.translateAndRotate(poseStack);
        for (String name : model.definition().flower().path()) { part = part.getChild(name); part.translateAndRotate(poseStack); }
        float size = 1 / state.modelScale;
        // the model's frame has y down; a block's has it up, its foot in the middle of its floor
        poseStack.scale(-size, -size, size);
        // the two y flips cancel out: the block stands in the body's turn, which this takes back
        poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(state.bodyRot - 180));
        poseStack.translate(-.5F, 0, -.5F);
        parts.clear();
        // the same variant wherever it is drawn: a random one would flicker between frames
        random.setSeed(42L);
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state.flower).collectParts(random, parts);
        for (BlockStateModelPart piece : parts)
            for (Direction side : SIDES)
                for (BakedQuad quad : piece.getQuads(side))
                    collector.submitCustomGeometry(poseStack, quad.materialInfo().itemRenderType(), (pose, buffer) -> face(pose, buffer, quad, lightCoords));
        poseStack.popPose();
    }

    private static void face(PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer, BakedQuad quad, int light) {
        Vector3f at = new Vector3f();
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            pose.pose().transformPosition(quad.position(i), at);
            long uv = quad.packedUV(i);
            buffer.addVertex(at.x, at.y, at.z, -1, UVPair.unpackU(uv), UVPair.unpackV(uv), OverlayTexture.NO_OVERLAY, light, 0, 1, 0);
        }
    }
}
