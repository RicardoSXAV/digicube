package com.digicube.fabric.client.model;

import com.digicube.Constants;
import com.digicube.digimon.AuthoredAttacks;
import com.digicube.digimon.CounterAttacks;
import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.FlowerHabits;
import com.digicube.digimon.CompoundAttacks;
import com.digicube.fabric.client.render.DigimonRenderState;
import com.digicube.fabric.client.render.NativeEffectState;
import com.digicube.fabric.client.render.TectonicWaveRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Muchomon's drawn body against the server's tables: the beak and the wing that strike, his feet, the flower he picks. */
public final class NativeMuchomonRegressionTest {
    private static final float SCALE = .375F;
    private static final Map<String, List<String>> STRUCK = Map.of("beak", List.of("root", "hips", "chest", "neck", "head", "beak"),
            "left_elbow", List.of("root", "hips", "chest", "left_shoulder", "left_elbow"),
            "left_hand", List.of("root", "hips", "chest", "left_shoulder", "left_elbow", "left_hand"));
    private static int checks;
    private static double worst;

    private NativeMuchomonRegressionTest() {}

    private static PoseStack stack() {
        var s = new PoseStack();
        TectonicWaveRenderer.applyWorldTransform(s, 0, SCALE);
        s.translate(0, EntityModel.MODEL_Y_OFFSET, 0);
        return s;
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    private static double lowest(ModelPart root) {
        return lowest(root, "");
    }

    private static double lowest(ModelPart root, String suffix) {
        double[] low = {Double.MAX_VALUE};
        root.visit(stack(), (pose, path, index, cube) -> {
            if (!path.endsWith(suffix)) return;
            for (var polygon : cube.polygons) for (var vertex : polygon.vertices())
                low[0] = Math.min(low[0], pose.pose().transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), new Vector3f()).y);
        });
        return low[0];
    }

    private static Vec3 at(ModelPart part, List<String> path) {
        return at(part, path, 0, 0, 0);
    }

    /** The point ({@code x}, {@code y}, {@code z}) px of the last part of {@code path}, in blocks. */
    private static Vec3 at(ModelPart part, List<String> path, float x, float y, float z) {
        var s = stack();
        part.translateAndRotate(s);
        for (String name : path) { part = part.getChild(name); part.translateAndRotate(s); }
        var v = s.last().pose().transformPosition(x / 16, y / 16, z / 16, new Vector3f());
        return new Vec3(v.x, v.y, v.z);
    }

    /** Where his claws close on the flower: the palm in his hand's frame, and the stem this far up from its foot (px). */
    private static final float[] PALM = {0, 8.5F, -1.5F};
    private static final float GRIP = 15;

    /** @param args unused */
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        DigimonSpeciesBootstrap.registerBuiltIn();
        var species = DigimonSpeciesRegistry.getOrThrow(Constants.id("muchomon"));
        check(species.body().modelScale() == SCALE, "the sheet's scale");
        var definition = NativeGroundModel.definitions().get(species.id());
        var root = definition.createLayer().bakeRoot();
        var model = new NativeGroundModel(root, definition);
        var clips = new NativeAnimationSet(root, definition.animation());
        var state = new DigimonRenderState();
        state.modelScale = SCALE;
        state.attackAnimation.start(0);
        for (var attack : CompoundAttacks.castables(species.attacks())) {
            if (attack.kind() == DigimonAttack.Kind.COMPOUND) continue;
            for (boolean mirrored : attack.alternateSides() ? new boolean[]{false, true} : new boolean[]{false}) {
                String clip = attack.animationName(mirrored);
                check(clips.has(clip) && clips.length(clip) == attack.durationTicks(), clip + " lasts as long as its move");
                state.attackDefinition = attack;
                state.attackAnimationName = clip;
                var authored = AuthoredAttacks.get(attack);
                var struck = new HashMap<Integer, Integer>();
                for (float t = 0; t <= attack.durationTicks(); t += .125F) {
                    state.ageInTicks = t;
                    model.setupAnim(state);
                    check(lowest(root) > -.03, clip + " keeps its feet on the floor at " + t + ": " + lowest(root));
                    if (clip.equals("counter_slap_stumble")) {
                        // A wing scraping the floor can disguise a floating torso. Measure the seat itself.
                        if (t == 9 || t >= 13 && t <= 17)
                            check(lowest(root, "/torso") < .025, "stumble lands and sits on the ground at " + t);
                        if (t == 9) for (String side : List.of("left", "right"))
                            check(lowest(root, "/" + side + "_toes") > .3, side + " toes kick up at the landing");
                        if (t == 21.5F) check(lowest(root) > .05, "wingbeat lifts him out of the stumble");
                        if (t == 25) check(lowest(root) < .025, "back on the ground before the guard returns");
                    }
                    boolean followUp = CounterAttacks.followUp(attack);
                    if (authored == null || !followUp && t < 2 || t > attack.durationTicks() - 3) continue;
                    var boxes = authored.sample(t, false, mirrored);
                    for (int i = 0; i < boxes.length; i++) {
                        if (boxes[i] == null) continue;
                        struck.merge(i, 1, Integer::sum);
                        var box = boxes[i].world(Vec3.ZERO, 0, 0);
                        float at = t;
                        // every corner of the drawn part lies on the struck box
                        ModelPart part = root;
                        var s = stack();
                        part.translateAndRotate(s);
                        var path = STRUCK.get(authored.parts().get(i));
                        for (String name : path) { part = part.getChild(name); part.translateAndRotate(s); }
                        // (visited in its own pose, taken back out of the stack)
                        var own = new PoseStack();
                        part.translateAndRotate(own);
                        var back = own.last().pose().invert(new org.joml.Matrix4f());
                        s.mulPose(back);
                        part.visit(s, (pose, name, index, cube) -> { if (name.isEmpty()) for (var polygon : cube.polygons) for (var vertex : polygon.vertices()) {
                            var v = pose.pose().transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), new Vector3f());
                            var d = new Vec3(v.x, v.y, v.z).subtract(box.center());
                            double out = 0;
                            for (Vec3 axis : new Vec3[]{box.x(), box.y(), box.z()}) out = Math.max(out, Math.abs(d.dot(axis.normalize())) - axis.length());
                            worst = Math.max(worst, out);
                            check(out < .03, clip + " strikes where " + path.getLast() + " is drawn at " + at + ": off by " + out);
                        } });
                    }
                }
                if (CounterAttacks.answers(attack)) check(!struck.isEmpty(), clip + " strikes with its body");
            }
        }
        state.attackAnimation.stop();
        state.attackAnimationName = null;
        state.attackDefinition = null;

        // Follow each note from the bill through the quiet part of the idle and across the loop boundary.
        var effects = definition.attackEffects();
        var fxRoot = NativeEffectModel.createLayer(effects.effect()).bakeRoot();
        var fxModel = new NativeEffectModel(fxRoot, effects.effect());
        var fx = new NativeEffectState();
        fx.clip = effects.clips().get("idle");
        fx.faceCamera = effects.faceCamera();
        fx.scale = SCALE;
        check(fx.clip != null && fxModel.loops(fx.clip) && fxModel.length(fx.clip) == clips.length("idle"),
                "song notes loop on the body's idle clock");
        for (float t = 0; t < 200; t += .25F)
            check(fxModel.showsSprite(fx.clip, t) == (t >= 113 && t < 166), "idle sprite pass at " + t);
        for (int i = 0; i < 8; i++) {
            String note = "cardSong" + i;
            var card = fxRoot.getChild("origin").getChild(note);
            var path = List.of("origin", note);
            float start = 113 + 6 * i;
            state.ageInTicks = fx.tick = start;
            model.setupAnim(state);
            fxModel.setupAnim(fx);
            var source = at(fxRoot, path);
            var bill = at(root, STRUCK.get("beak"), 0, 1.35F, -12.25F);
            check(card.visible && source.distanceTo(bill) < .08, note + " starts at the bill");
            fx.tick = start + 9;
            fxModel.setupAnim(fx);
            check(card.visible && at(fxRoot, path).y > source.y + .3, note + " floats up");
            for (float quiet : new float[]{start - 1, start + 11, 180, 200, 0}) {
                fx.tick = quiet;
                fxModel.setupAnim(fx);
                check(!card.visible, note + " stays hidden at " + quiet);
            }
        }

        // The sway: every step stands on the floor, at rest and on the move.
        state.sway = 1;
        for (int step = 0; step <= 6; step++) for (float amount : new float[]{0, .5F, 1}) for (float t = 0; t < 20; t += .5F) {
            state.swayGauge = step / 6F; state.ageInTicks = t; state.groundAnimationAmount = amount; state.groundAnimationPhase = t;
            model.setupAnim(state);
            check(amount > 0 || lowest(root) > -.03, "sway " + step + " stands on the floor at " + t + ": " + lowest(root));
        }
        // During each half-cycle one sole cancels the ground travel, including under the full fighting sway.
        var gait = species.locomotion().groundGait();
        for (int direction = 1; direction <= 3; direction++) {
            state.gaitShares = new float[4];
            state.gaitShares[direction] = 1;
            var stride = switch (direction) {
                case 1 -> new Vec3(0, 0, -gait.backStride());
                case 2 -> new Vec3(gait.sideStride(), 0, 0);
                default -> new Vec3(-gait.sideStride(), 0, 0);
            };
            for (float amount : new float[]{.25F, .5F, .75F, 1}) for (String side : List.of("left", "right")) {
                var foot = List.of("root", "hips", side + "_thigh", side + "_shin", side + "_foot");
                float start = side.equals("left") ? 0 : gait.cycleTicks() / 2;
                Vec3 down = null;
                for (float t = 0; t <= gait.cycleTicks() / 2; t += .125F) {
                    state.groundAnimationPhase = start + t;
                    state.ageInTicks = 2 * t;
                    state.groundAnimationAmount = amount;
                    model.setupAnim(state);
                    var sole = at(root, foot, 0, 6.3424F, -6).add(stride.scale(SCALE * amount * t / gait.cycleTicks()));
                    if (down == null) down = sole;
                    check(Math.abs(sole.y) < .006 && sole.distanceTo(down) < .006,
                            side + " sole slides at " + t + " in direction " + direction + " at " + amount + ": " + sole);
                    check(lowest(root) > -.03, "ground clearance in direction " + direction + " at " + t);
                }
            }
        }
        state.gaitShares = new float[]{1, 0, 0, 0};
        state.sway = 0; state.groundAnimationAmount = 0;

        // The flower: where the server stands him for it, until he picks it; then in his wing, and back in the ground once planted.
        var habit = FlowerHabits.get(species.id());
        var flower = definition.flower();
        var bloom = definition.effectsFor(flower.clip());
        check(bloom != null && definition.effectModels().contains(bloom.effect()) && bloom.unshaded()
                && bloom.faceCamera().contains("note"), "flower sprites registered with their own lighting and facing");
        check(definition.effectsFor("idle") == effects && definition.effectsFor("tropical_beak_jab") == effects,
                "borrowing a flower leaves the song and attacks on their own model");
        var petals = new NativeEffectModel(NativeEffectModel.createLayer(bloom.effect()).bakeRoot(), bloom.effect());
        String sniff = bloom.clips().get(flower.clip());
        check(sniff != null && !petals.loops(sniff) && petals.length(sniff) == habit.length()
                && !petals.showsSprite(sniff, 0) && petals.showsSprite(sniff, 40)
                && !petals.showsSprite(sniff, habit.length()), "flower effects follow the sniff and end with it");
        check(habit.pick() == flower.from() && habit.plant() == flower.until() && clips.length(flower.clip()) == habit.length(), "the habit's ticks are the clip's");
        for (float t = 4; t <= habit.length() - 6; t += .5F) {
            state.flowerTick = t;
            model.setupAnim(state);
            check(lowest(root) > -.04, "he stands on the floor with the flower at " + t + ": " + lowest(root));
            var foot = at(root, flower.path());
            if (t <= habit.pick()) check(foot.distanceTo(habit.bed()) < .01, "the flower stands at " + habit.bed() + ", drawn at " + foot + " at " + t);
            else if (t >= habit.press()) check(foot.distanceTo(habit.bed()) < .01, "it is planted back at " + habit.bed() + ", drawn at " + foot + " at " + t);
            else if (t > habit.pick() + 8 && t < habit.lower()) {
                // the model's y is down: up the stem is -y
                Vec3 held = at(root, flower.path(), 0, -GRIP, 0), palm = at(root, STRUCK.get("left_hand"), PALM[0], PALM[1], PALM[2]);
                check(foot.y > .1 && held.distanceTo(palm) < .08, "it is in his claws at " + t + ": stem at " + held + ", palm at " + palm);
            }
        }
        Constants.LOG.info("Muchomon native parity: {} checks, worst error {} blocks", checks, worst);
    }
}
