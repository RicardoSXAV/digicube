package com.digicube.fabric.client.render;

import com.digicube.entity.DigimonEntity;
import com.digicube.platform.ClientServices;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Shared entity extraction and drawing hooks called by each loader at vanilla's corresponding phase. */
public final class EntityRenderHooks {
    private EntityRenderHooks() {}

    /** Extracts living marks, body effects, outlines and the animated rider seat. */
    public static void extract(Entity entity, EntityRenderState state, float partialTick) {
        if (entity instanceof net.minecraft.world.entity.player.Player player
                && state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState avatar)
            GlideVisuals.extract(player, avatar, partialTick);
        CombatMarkBadges.MARKS.set(state, !Minecraft.getInstance().gui.hud.isHidden()
                && entity instanceof LivingEntity living ? CombatMarkBadges.read(living, partialTick) : null);
        // Deadly Shade's ink stains the body it hit (MixinLivingEntityRenderer draws it darker while the mark lasts).
        com.digicube.fabric.client.render.InkedVisuals.INK.set(state,
                entity instanceof LivingEntity living ? com.digicube.fabric.client.render.InkedVisuals.ink(living) : null);
        // A Burned body glows and burns in its own flames (BurnedVisuals, MixinEntityRenderDispatcher), never under
        // vanilla's sheet of fire.
        float burn = entity instanceof LivingEntity living ? com.digicube.fabric.client.render.BurnedVisuals.burn(living) : 0;
        com.digicube.fabric.client.render.BurnedVisuals.BURNING.set(state, burn <= 0 ? null : new com.digicube.fabric.client.render.BurningFlames.Burning(
                com.digicube.fabric.client.render.BurnedVisuals.heat(burn, entity.tickCount + partialTick, entity.getId()), burn, entity.getId()));
        if (burn > 0) state.displayFireAnimation = false;
        // A body an electric shot shocked crackles with lightning for a moment (ShockedBodies, MixinEntityRenderDispatcher).
        com.digicube.fabric.client.render.ShockedBodies.SHOCKED.set(state,
                entity instanceof LivingEntity living ? com.digicube.fabric.client.render.ShockedBodies.shocked(living, partialTick) : null);
        // The partner under the crosshair is outlined in blue, where a soft target keeps the white of vanilla.
        if (entity == com.digicube.fabric.client.party.PartyClient.aimedPartner()) state.outlineColor = com.digicube.fabric.client.party.PartyClient.AIM_OUTLINE;
        // So is the prey a press of the hold would take, in the colour of its tile.
        if (entity == com.digicube.fabric.client.party.RiderControls.grabPrey()) state.outlineColor = com.digicube.fabric.client.party.RiderControls.GRAB_OUTLINE;
        RiderVisuals.POSE.set(state, null);
        RiderVisuals.YAW.set(state, null);
        RiderVisuals.LEAN.set(state, null);
        if (entity.getVehicle() instanceof DigimonEntity mount
                && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(mount) instanceof DigimonRenderer renderer) {
            var visual = renderer.riderVisual(mount, partialTick);
            if (visual != null) {
                var offset = visual.offset().yRot(-Mth.rotLerp(partialTick, mount.yRotO, mount.getYRot()) * Mth.DEG_TO_RAD);
                state.passengerOffset = state.passengerOffset == null ? offset : state.passengerOffset.add(offset);
                RiderVisuals.POSE.set(state, visual.pose());
                if (Math.abs(visual.yaw()) > .01F) RiderVisuals.YAW.set(state, visual.yaw());
                if (visual.lean() != null) RiderVisuals.LEAN.set(state, visual.lean());
            }
        }
    }

    /** Draws burn flames and shock crackles after the body. */
    public static void submitBodyEffects(EntityRenderState state, CameraRenderState camera, PoseStack pose, SubmitNodeCollector collector) {
        BurningFlames.Burning burning = BurnedVisuals.BURNING.get(state);
        if (burning != null && !state.isInvisible) BurningFlames.submit(state, burning, pose, collector, camera.orientation);
        var shocked = com.digicube.fabric.client.render.ShockedBodies.SHOCKED.get(state);
        if (shocked != null && !state.isInvisible) com.digicube.fabric.client.render.ShockCrackle.submit(state, shocked, pose, collector);
    }

    /** Fits player and armor legs to the animated mount pose. */
    public static void fitRiderLegs(HumanoidRenderState state, ModelPart leftLeg, ModelPart rightLeg) {
        var pose = RiderVisuals.POSE.get(state);
        if (state.isPassenger && pose != null) {
            leftLeg.xRot = rightLeg.xRot = pose.pitch();
            leftLeg.yRot = -pose.splay();
            rightLeg.yRot = pose.splay();
            leftLeg.zRot = -pose.roll();
            rightLeg.zRot = pose.roll();
            // A wide back is straddled from wider hips: each leg down its own side.
            leftLeg.x += pose.hips();
            rightLeg.x -= pose.hips();
        }
    }

    /** Turns the rider with the seat while retaining the head direction. */
    public static void turnWithSeat(LivingEntityRenderState state) {
        Float yaw = com.digicube.fabric.client.render.RiderVisuals.YAW.get(state);
        if (yaw == null) return;
        state.bodyRot += yaw;
        state.yRot = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(state.yRot - yaw), -85, 85);
    }

    /** Compensates the head pitch for the animated seat lean. */
    public static void lookPastLean(LivingEntityRenderState state) {
        float[] lean = com.digicube.fabric.client.render.RiderVisuals.LEAN.get(state);
        if (lean == null) return;
        state.xRot = net.minecraft.util.Mth.clamp(state.xRot - lean[0], -85, 85);
    }

    /** Tilts the rider around the seat after the body heading is applied. */
    public static void leanWithSeat(LivingEntityRenderState state, PoseStack pose, float scale) {
        float[] lean = com.digicube.fabric.client.render.RiderVisuals.LEAN.get(state);
        if (lean == null) return;
        float seat = .6F * scale;
        pose.translate(0, seat, 0);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-lean[0]));
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-lean[1]));
        pose.translate(0, -seat, 0);
    }

    /** Applies the burn glow and ink stain to a living model tint. */
    public static int tint(Object state, int tint) {
        if (!ClientServices.PLATFORM.carriesRenderData(state)) return tint;
        var burning = com.digicube.fabric.client.render.BurnedVisuals.BURNING.get(state);
        Float ink = InkedVisuals.INK.get(state);
        if (burning != null) tint = com.digicube.fabric.client.render.BurnedVisuals.tint(tint, burning.heat());
        return ink == null || ink <= 0 ? tint : InkedVisuals.tint(tint, ink);
    }
}
