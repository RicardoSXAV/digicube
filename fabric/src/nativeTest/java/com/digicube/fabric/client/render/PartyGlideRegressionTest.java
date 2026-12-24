package com.digicube.fabric.client.render;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.fabric.client.model.NativeGroundModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import org.joml.Vector3f;

/** Test contacts in the moving wrist frame and the full standing pose with live tracking. */
public final class PartyGlideRegressionTest {
    private PartyGlideRegressionTest() {}

    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        DigimonSpeciesBootstrap.registerBuiltIn();
        var id = Constants.id("piyomon");
        var def = NativeGroundModel.definitions().get(id);
        var scale = DigimonSpeciesRegistry.getOrThrow(id).body().modelScale();
        var carrier = new GlideVisuals.Carrier(id);
        if (def.texture("glide", 0).equals(def.texture())) throw new AssertionError("missing effort expression");
        if (carrier.texture(24.75F).equals(carrier.texture(0)) || !carrier.texture(28).equals(carrier.texture(0)))
            throw new AssertionError("glide expression clock");
        testIdle(def);
        int contacts = 0;
        float worst = 0;
        for (boolean slim : new boolean[]{false, true}) for (boolean left : new boolean[]{true, false}) {
            var avatar = LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot();
            var rescue = new com.digicube.party.PartyGlide.Catch(1, 0, net.minecraft.world.phys.Vec3.ZERO, 0, 7, left);
            var state = new net.minecraft.client.renderer.entity.state.AvatarRenderState();
            float lastPitch = 1, lastRoll = 1;
            for (int frame = 0; frame < 112; frame++) {
                float tick = frame * .25F;
                var grip = GlideVisuals.frame(rescue, 7 + tick);
                var a = avatar.getChild("left_arm");
                var b = avatar.getChild("right_arm");
                a.resetPose();
                b.resetPose();
                var free = left ? b : a;
                free.xRot = frame % 2 == 0 ? 1.3F : -1.3F;
                free.zRot = -.2F;
                free.yRot = .4F;
                GlideVisuals.poseArms(a, b, grip, state);
                float roll = grip.side() * free.zRot;
                if (free.xRot > lastPitch + 1e-5F || roll > lastRoll + 1e-5F || free.yRot != 0
                        || roll < .159F || free.xRot < .129F || tick == 0 && roll < .45F
                        || tick > 22 && (roll > .17F || free.xRot > .14F))
                    throw new AssertionError("free arm failed to settle at " + tick);
                lastPitch = free.xRot;
                lastRoll = roll;
                state.attackTime = .5F;
                state.attackArm = left ? net.minecraft.world.entity.HumanoidArm.RIGHT : net.minecraft.world.entity.HumanoidArm.LEFT;
                free.xRot = -.8F;
                GlideVisuals.poseArms(a, b, grip, state);
                if (free.xRot != -.8F) throw new AssertionError("free arm action overridden");
                state.attackTime = 0;
                carrier.pose(grip);
                var pose = new PoseStack();
                var hand = grip.pose().wrist(net.minecraft.world.phys.Vec3.ZERO, 0, 1, grip.side());
                pose.mulPose(com.mojang.math.Axis.XP.rotation(grip.pose().tilt()));
                pose.translate(-hand.x, hand.y, -hand.z);
                GlideVisuals.attach(pose, 1, scale, grip);
                var player = new PoseStack();
                player.mulPose(com.mojang.math.Axis.XP.rotation(grip.pose().tilt()));
                player.scale(-.9375F, -.9375F, .9375F);
                player.translate(0, EntityModel.MODEL_Y_OFFSET, 0);
                var arm = bounds(avatar, player, left ? "left_arm" : "right_arm");
                for (String side : new String[]{"left", "right"}) {
                    var foot = bounds(carrier.root(), pose, side + "_foot");
                    var toes = bounds(carrier.root(), pose, side + "_toes");
                    var claws = bounds(carrier.root(), pose, side + "_talons");
                    if (toes[0].y > arm[1].y - .04F || claws[0].y > arm[1].y - .10F
                            || claws[0].z > arm[0].z - .045F || Math.abs(claws[1].z - arm[0].z) > .025F)
                        throw new AssertionError(side + " lost grip at " + tick);
                    float error = Math.abs(foot[0].y - arm[1].y);
                    worst = Math.max(error, worst);
                    if (error > .002F || overlap(foot, arm, 0) < .045F || overlap(foot, arm, 2) < .15F)
                        throw new AssertionError(side + " grip at " + tick + " slim=" + slim + " gap=" + error
                                + " overlap=" + overlap(foot, arm, 0) + "," + overlap(foot, arm, 2));
                    contacts++;
                }
            }
        }
        Constants.LOG.info("[native-glide] PASS contacts={} worst vertical error={} blocks", contacts, worst);
    }

    private static void testIdle(NativeGroundModel.Definition def) {
        var model = new NativeGroundModel(def.createLayer().bakeRoot(), def);
        var state = new DigimonRenderState();
        state.species = def.species();
        var lids = new java.util.HashSet<net.minecraft.resources.Identifier>();
        for (int i = 0; i < 96; i++) {
            state.ageInTicks = 26 + i / 16F;
            lids.add(model.texture(state));
        }
        if (lids.size() < 7) throw new AssertionError("missing intermediate eyelids");
        state.stillTicks = 240;
        int taps = 0;
        for (int i = 0; i <= 240; i++) {
            float tick = 55 + i / 8F;
            state.ageInTicks = 240 + tick;
            state.xRot = 45;
            state.yRot = -80;
            model.setupAnim(state);
            float tip = bounds(model.root(), new PoseStack(), "bill")[1].y * 16;
            boolean planted = tick >= 67.25F && tick <= 67.75F || tick >= 76.5F && tick <= 77;
            if (tip > 24.01F || planted && tip < 23.99F)
                throw new AssertionError("bill height " + tip + " at " + tick);
            if (planted) taps++;
        }
        int visits = 0, last = -10;
        for (int i = 0; i < 32; i++) {
            state.ageInTicks = i * 240 + 67.5F;
            state.stillTicks = 240;
            model.setupAnim(state);
            if (bounds(model.root(), new PoseStack(), "bill")[1].y * 16 > 23.99F) {
                if (i - last < 3) throw new AssertionError("repeated peck");
                last = i;
                visits++;
            }
            state.stillTicks = 3;
            model.setupAnim(state);
            if (bounds(model.root(), new PoseStack(), "bill")[1].y * 16 > 23)
                throw new AssertionError("peck while settling");
        }
        if (visits != 8) throw new AssertionError("peck count " + visits);
        Constants.LOG.info("[native-glide] PASS grounded bill samples={} blink textures={} pecks={}/32 cycles",
                taps, lids.size(), visits);
    }

    private static float overlap(Vector3f[] a, Vector3f[] b, int axis) {
        return Math.min(a[1].get(axis), b[1].get(axis)) - Math.max(a[0].get(axis), b[0].get(axis));
    }

    private static Vector3f[] bounds(ModelPart root, PoseStack pose, String link) {
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY), max = new Vector3f(Float.NEGATIVE_INFINITY);
        root.visit(pose, (matrix, path, index, cube) -> {
            if (!path.endsWith("/" + link)) return;
            for (var polygon : cube.polygons) for (var v : polygon.vertices()) {
                var p = matrix.pose().transformPosition(v.worldX(), v.worldY(), v.worldZ(), new Vector3f());
                min.min(p);
                max.max(p);
            }
        });
        if (!min.isFinite()) throw new AssertionError(link);
        return new Vector3f[]{min, max};
    }
}
