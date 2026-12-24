package com.digicube.fabric.client.render;

import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.model.NativeAnimationSet;
import com.digicube.fabric.client.model.NativeGroundModel;
import com.digicube.fabric.client.model.NativeModelGeometry;
import com.digicube.party.PartyGlide;
import com.digicube.platform.ClientServices;
import com.digicube.platform.Services;
import com.digicube.platform.services.RenderDataKey;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** One clock for the real flying partner and the arm reaching for it. */
public final class GlideVisuals {
    record Frame(int side, float tick, float reach, float grip, PartyGlide.Suspension pose) {}
    record Flight(Frame frame, Vec3 offset, float yaw, float scale) {}
    private static final RenderDataKey<Frame> FRAME = ClientServices.PLATFORM.renderDataKey();
    private final Map<Identifier, Carrier> models = new HashMap<>();

    public static void tick(Minecraft client) {
        var player = client.player;
        if (player == null) return;
        var grip = Services.PLATFORM.glide(player);
        if (grip != null && grip.age(player, 0) >= grip.approach()
                && PartyGlide.falling(player, client.options.keyJump.isDown(), player.getDeltaMovement().y)) {
            PartyGlide.brake(player);
        }
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    static Frame frame(PartyGlide.Catch grip, float age) {
        float tick = age - grip.approach();
        return new Frame(grip.side(), tick, smooth(age / (.83F * grip.approach())),
                smooth(1 + tick / 3.5F), PartyGlide.suspension(Math.max(0, tick)));
    }

    public static void extract(Player player, AvatarRenderState state, float partial) {
        var grip = Services.PLATFORM.glide(player);
        FRAME.set(state, grip == null ? null : frame(grip, grip.age(player, partial)));
    }

    static Flight flight(DigimonEntity bird, float partial) {
        if (!bird.getLocomotion().partyGlide() || !(bird.getOwner() instanceof Player player)) return null;
        var grip = Services.PLATFORM.glide(player);
        if (grip == null || grip.entity() != bird.getId()) return null;
        float age = grip.age(player, partial);
        var frame = frame(grip, age);
        float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        Vec3 hand = frame.pose().wrist(player.getPosition(partial), yaw, player.getScale(), grip.side());
        float facing = grip.facing(hand, yaw, age);
        Vec3 offset = grip.point(hand, age).subtract(bird.getPosition(partial));
        return new Flight(frame, offset, facing, Mth.lerp(frame.grip(), 1, player.getScale()));
    }

    public static void suspend(HumanoidRenderState state, ModelPart left, ModelPart right,
                               ModelPart leftLeg, ModelPart rightLeg) {
        if (!(state instanceof AvatarRenderState)) return;
        Frame frame = FRAME.get(state);
        if (frame == null) return;
        poseArms(left, right, frame, state);
        float w = frame.grip();
        var p = frame.pose();
        leftLeg.xRot = Mth.lerp(w, leftLeg.xRot, p.trail() + p.stride());
        rightLeg.xRot = Mth.lerp(w, rightLeg.xRot, p.trail() - p.stride());
        leftLeg.zRot = Mth.lerp(w, leftLeg.zRot, -.065F);
        rightLeg.zRot = Mth.lerp(w, rightLeg.zRot, .065F);
    }

    static void poseArms(ModelPart left, ModelPart right, Frame frame, HumanoidRenderState state) {
        int sign = frame.side();
        ModelPart arm = sign > 0 ? left : right, free = sign > 0 ? right : left;
        float w = frame.reach();
        arm.x = Mth.lerp(w, arm.x, 5F * sign);
        arm.y = Mth.lerp(w, arm.y, frame.pose().shoulder());
        arm.z *= 1 - w;
        arm.xRot = Mth.lerp(w, arm.xRot, -(float) Math.PI + frame.pose().tilt());
        arm.yRot *= 1 - w;
        arm.zRot *= 1 - w;
        var freeSide = sign > 0 ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
        if (!(sign > 0 ? state.rightHandItemStack : state.leftHandItemStack).isEmpty()
                || state.attackTime > 0 && state.attackArm == freeSide) return;
        // Open for balance on impact, then settle under gravity independently of the walk and wing clocks.
        float load = frame.grip();
        float t = Math.max(0, frame.tick()) * .33F;
        float settle = (1 + t) * (float) Math.exp(-t);
        free.zRot = Mth.lerp(load, free.zRot, sign * (.16F + .32F * settle));
        free.xRot = Mth.lerp(load, free.xRot, .13F + .20F * settle);
        free.yRot *= 1 - load;
    }

    /** Submit at the partner's own render pass so it is visible even when the camera hides its owner. */
    void submit(DigimonRenderState state, PoseStack pose, SubmitNodeCollector collector) {
        if (state.isInvisible) return;
        Flight flight = state.glide;
        Carrier model = models.computeIfAbsent(state.species, Carrier::new);
        pose.pushPose();
        pose.translate(flight.offset().x, flight.offset().y, flight.offset().z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - flight.yaw()));
        attach(pose, flight.scale(), model.size, flight.frame());
        collector.submitModel(model, state, pose, RenderTypes.entityCutout(model.texture(flight.frame().tick())),
                state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
        pose.popPose();
    }

    static void attach(PoseStack pose, float playerScale, float partnerScale, Frame frame) {
        float size = playerScale * partnerScale;
        pose.scale(-size, -size, size);
        pose.mulPose(Axis.XP.rotation(frame.pose().tilt() * frame.grip()));
        pose.translate(0, -1.5, 0);
    }

    static final class Carrier extends EntityModel<DigimonRenderState> {
        private final NativeAnimationSet animation;
        private final NativeGroundModel.Definition definition;
        private final float size;

        Carrier(Identifier species) {
            this(NativeGroundModel.definitions().get(species));
        }

        Carrier(NativeGroundModel.Definition def) {
            super(NativeModelGeometry.apply(def.createLayer().bakeRoot(), def.geometry()));
            animation = new NativeAnimationSet(root(), def.animation());
            definition = def;
            size = DigimonSpeciesRegistry.getOrThrow(def.species()).body().modelScale();
        }

        Identifier texture(float tick) {
            return tick < -1 ? definition.texture() : definition.texture("glide", Math.max(0, tick) % animation.length("glide"));
        }

        @Override
        public void setupAnim(DigimonRenderState state) {
            pose(state.glide.frame());
        }

        void pose(Frame frame) {
            resetPose();
            animation.hideMembranes();
            if (frame.grip() < 1) animation.apply("flutter", frame.tick() + animation.length("flutter"), 1 - frame.grip());
            if (frame.grip() > 0) animation.apply("glide", frame.tick() + animation.length("glide"), frame.grip());
        }
    }
}
