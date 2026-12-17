package com.digicube.fabric.client.model;

import com.digicube.Constants;
import com.digicube.digimon.AuthoredAttacks;
import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.AttackGeometry;
import com.digicube.fabric.client.render.DigimonRenderState;
import com.digicube.fabric.client.render.TectonicWaveRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/** Yokomon's drawn body against the server's tables: the blowing mouth, the flower Petal Slam strikes with, the roots on the floor and the painted faces. */
public final class NativePyocomonRegressionTest {
    private static final List<String> BULB = List.of("root", "body", "bulb"), FLOWER = List.of("root", "body", "bulb", "neck", "calyx", "corolla");
    private static final List<String> PAD = List.of("root", "body", "fan"), ANKLE = List.of("root", "body", "fan", "stock");
    private static final float SCALE = .375F;
    private static int checks;
    private static double worst;

    private NativePyocomonRegressionTest() {}

    private static PoseStack stack(float yaw, Vec3 origin) {
        var s = new PoseStack();
        s.translate(origin.x, origin.y, origin.z);
        TectonicWaveRenderer.applyWorldTransform(s, yaw, SCALE);
        s.translate(0, EntityModel.MODEL_Y_OFFSET, 0);
        return s;
    }

    /** A point of a part (model pixels, in the part's own frame) as the renderer places it. */
    private static Vec3 point(ModelPart model, List<String> path, double x, double y, double z, float yaw, Vec3 origin) {
        var s = stack(yaw, origin);
        model.translateAndRotate(s);
        for (String name : path) {
            model = model.getChild(name);
            model.translateAndRotate(s);
        }
        var v = s.last().pose().transformPosition((float) x / 16, (float) y / 16, (float) z / 16, new Vector3f());
        return new Vec3(v.x, v.y, v.z);
    }

    private static void near(Vec3 expected, Vec3 actual, String label) {
        double error = expected.distanceTo(actual);
        worst = Math.max(worst, error);
        check(error <= .004, label + " error=" + error + " expected=" + expected + " actual=" + actual);
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    /** The lowest drawn vertex above the floor, in blocks. */
    private static double lowest(ModelPart root) {
        double[] low = {Double.MAX_VALUE};
        root.visit(stack(0, Vec3.ZERO), (pose, path, index, cube) -> {
            for (var polygon : cube.polygons) for (var vertex : polygon.vertices())
                low[0] = Math.min(low[0], pose.pose().transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), new Vector3f()).y);
        });
        return low[0];
    }

    /** The pose of a part in the model's own pixels. */
    private static Matrix4f pose(ModelPart model, List<String> path) {
        var s = new PoseStack();
        model.translateAndRotate(s);
        for (String name : path) {
            model = model.getChild(name);
            model.translateAndRotate(s);
        }
        return new Matrix4f(s.last().pose());
    }

    /** The ankle joins the pad of roots to the body: its foot's four corners under the pad's top, its head's four inside the bulb. */
    private static void joined(ModelPart root, String label) {
        var ankle = pose(root, ANKLE);
        var pad = pose(root, PAD).invert().mul(ankle);
        var bulb = pose(root, BULB).invert().mul(ankle);
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
            var foot = pad.transformPosition(2.5F * x / 16, 0, 2.5F * z / 16, new Vector3f()).mul(16);
            check(foot.y > -2 && foot.y < 1, label + " lifts its body off its roots: " + foot);
            var head = bulb.transformPosition(2.5F * x / 16, -11 / 16F, 2.5F * z / 16, new Vector3f()).mul(16);
            check(Math.abs(head.x) < 8 && Math.abs(head.z) < 8 && head.y > -11 && head.y < 2, label + " shows the ankle's head: " + head);
        }
    }

    /** @param args unused */
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        DigimonSpeciesBootstrap.registerBuiltIn();
        var species = DigimonSpeciesRegistry.getOrThrow(Constants.id("pyocomon"));
        check(species.body().modelScale() == SCALE, "the sheet's scale");
        var definition = NativeGroundModel.definitions().get(species.id());
        var root = definition.createLayer().bakeRoot();
        var model = new NativeGroundModel(root, definition);
        var state = new DigimonRenderState();
        state.modelScale = SCALE;
        state.attackAnimation.start(0);
        for (var attack : species.attacks()) {
            state.attackDefinition = attack;
            state.attackAnimationName = attack.animationName(false);
            for (float t = 0; t <= attack.durationTicks(); t += .125F) {
                state.ageInTicks = t;
                model.setupAnim(state);
                float tick = state.attackAnimation.getTimeInMillis(state.ageInTicks) / 50F;
                // The first and last ticks blend with the pose under the attack; nothing leaves or strikes there.
                boolean blended = t < 2 || t > attack.durationTicks() - 3;
                check(lowest(root) > -.008, attack.id().getPath() + " keeps every root on the floor at " + t + ": " + lowest(root));
                joined(root, attack.id().getPath() + " at " + t);
                for (int heading = 0; heading < 360; heading += 45) {
                    var origin = new Vec3(13, 80, -19);
                    if (attack.kind() == DigimonAttack.Kind.BUBBLES) {
                        if (!blended) near(AttackGeometry.world(origin, attack.motion().sample(tick).mouth(), heading), point(root, BULB, 0, 1.2227, -10.4424, heading, origin), "mouth " + t);
                        continue;
                    }
                    var cells = AuthoredAttacks.get(attack).sample(tick, false, false);
                    if (tick < 7.6F || tick > 10) continue;
                    check(cells[0] != null, "the flower strikes at " + t);
                    var box = cells[0].world(origin, heading, 0);
                    for (int x : new int[]{-1, 1}) for (int y : new int[]{-1, 1}) for (int z : new int[]{-1, 1})
                        near(box.center().add(box.x().scale(x)).add(box.y().scale(y)).add(box.z().scale(z)),
                                point(root, FLOWER, 7.5 * x, -2.5 - 6 * y, -7.5 * z, heading, origin), "flower " + t);
                }
            }
        }
        check(definition.texture("bubble_blow", 5.999F).equals(definition.texture()) && definition.texture("bubble_blow", 19).equals(definition.texture()),
                "the eyes are open before and after the volley");
        check(!definition.texture("bubble_blow", 10).equals(definition.texture()), "the mouth is round as the bubbles leave");
        check(!definition.texture("idle", 31).equals(definition.texture()) && definition.texture("idle", 50).equals(definition.texture())
                && !definition.texture("idle", 31).equals(definition.texture("bubble_blow", 10)), "it blinks at rest, with its own face");
        check(definition.texture("petal_slam", 9).equals(definition.texture()), "it strikes with its eyes open");
        state.attackAnimation.stop();
        state.attackAnimationName = null;
        Constants.LOG.info("Yokomon native parity: {} checks, worst error {} blocks", checks, worst);
    }
}
