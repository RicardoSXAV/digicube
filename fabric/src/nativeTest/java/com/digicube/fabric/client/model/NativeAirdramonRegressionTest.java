package com.digicube.fabric.client.model;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.fabric.client.render.DigimonRenderState;
import com.digicube.fabric.client.render.TectonicWaveRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Airdramon's installed clips played through the compiled NativeGroundModel, its flight pose (FlightPose) and the chain
 * his spine trails as (TailChains, {@code posed} and {@code hangs}).
 *
 * <p>A body that never lands builds with no takeoff and no landing clip. Every mix of his postures, the low hover and the
 * glide among them, poses finitely and leaves the rider's seat within reach of where a hover holds it (it rides the
 * shoulders as they rear and level out); the path's pitch, the bank and a
 * whole barrel roll turn him about the seat. The chain keeps every link's length and bends no joint past its limit
 * holding still, setting off, cruising, through a hard turn, a flare and a roll; at speed the body streams out behind
 * the shoulders; hung in a hover and laid out in the low one, it settles with no joint nearer the ground than about the
 * catalog's {@code hangs}, and none ever under a share of it. A blink shows its painted socket and the next pose hides it again.
 */
public final class NativeAirdramonRegressionTest {
    private static final float SCALE = .5F;
    private static int checks;
    private static double worst;

    private static PoseStack stack(Vec3 origin, float yaw) {
        var s = new PoseStack(); s.translate(origin.x, origin.y, origin.z);
        TectonicWaveRenderer.applyWorldTransform(s, yaw, SCALE);
        s.translate(0, EntityModel.MODEL_Y_OFFSET, 0); return s;
    }
    private static Vec3 point(ModelPart root, List<String> path, Vec3 origin, float yaw) {
        var s = stack(origin, yaw);
        ModelPart part = root; part.translateAndRotate(s);
        for (String name : path) { part = part.getChild(name); part.translateAndRotate(s); }
        var v = s.last().pose().transformPosition(0, 0, 0, new org.joml.Vector3f());
        return new Vec3(v.x, v.y, v.z);
    }
    private static void near(Vec3 expected, Vec3 actual, double tolerance, String label) {
        double error = expected.distanceTo(actual); worst = Math.max(worst, error); checks++;
        if (error > tolerance) throw new AssertionError(label + " error=" + error + " expected=" + expected + " actual=" + actual);
    }
    private static void check(boolean condition, String label) { checks++; if (!condition) throw new AssertionError(label); }

    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        DigimonSpeciesBootstrap.registerBuiltIn();
        var species = DigimonSpeciesRegistry.getOrThrow(Constants.id("airdramon"));
        check(species.body().modelScale() == SCALE, "exported and installed at one scale");
        var flight = species.locomotion().flight();
        check(flight != null && flight.aloft() != null && species.locomotion().groundGait() == null, "a body that never lands and has no gait");
        check(flight.aloft().low() >= 2 && flight.cruiseHeight() > flight.aloft().low(), "its hovers keep it well over the ground");
        var mount = species.body().mount().orElseThrow().flight();
        check(mount != null && mount.agility() != null && mount.agility().soar() != null, "a mount that soars");
        var definition = NativeGroundModel.definitions().get(species.id());
        check(definition != null && definition.flight() != null && definition.flight().aloft() && definition.flight().beatClock(), "the catalog model is aloft, its postures on the wing clock");
        check(definition.tails().size() == 1 && definition.tails().getFirst().posed() && definition.tails().getFirst().hangs() >= 1, "its spine is a posed chain that hangs clear of the ground");
        var root = definition.createLayer().bakeRoot(); var model = new NativeGroundModel(root, definition);
        var paths = new HashMap<String, List<String>>();
        for (var part : NativeModelGeometry.mesh(definition.geometry()).parts()) paths.put(part.name(), List.of(part.path()));
        var state = new DigimonRenderState(); state.modelScale = SCALE;
        postures(model, root, state);
        face(model, root, state, paths);
        chain(model, root, state, paths, definition.tails().getFirst(), flight.aloft().low(), flight.cruiseHeight());
        Constants.LOG.info("Airdramon native checks passed: {} checks, worst error {} blocks", checks, String.format("%.4f", worst));
    }

    private static void reset(DigimonRenderState s) {
        s.flightPhase = FlightPhase.FLYING; s.flightPhaseTime = 40; s.groundAnimationAmount = 0; s.attackAnimation.stop(); s.attackAnimationName = null;
        s.flightCruise = s.flightDash = s.flightDive = s.flightBrake = s.flightBank = s.flightPitch = s.flightPower = s.swimRoll = 0;
        s.flightGlide = s.flightLow = 0; s.flightGround = 64; s.tails = null; s.bodyRot = 0; s.x = s.y = s.z = 0;
    }

    private static Vec3 seat(NativeGroundModel model, DigimonRenderState s) {
        s.mountAnchor = Vec3.ZERO;
        return model.riderOffset(s);
    }

    private static void postures(NativeGroundModel model, ModelPart root, DigimonRenderState s) {
        reset(s);
        Vec3 rest = seat(model, s);
        // cruise, dash, dive, brake, low, glide
        float[][] shares = {{0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 1, 0}, {0, 0, 0, 0, .5F, 0}, {1, 0, 0, 0, 0, 0}, {1, 0, 0, 0, 0, 1}, {.5F, 0, 0, 0, 1, .5F}, {1, 1, 0, 0, 0, 0},
                {1, 0, 1, 0, 0, 0}, {1, 0, .5F, 0, 0, 1}, {0, 0, 0, 1, 0, 0}, {.5F, .5F, .3F, .2F, .4F, .6F}};
        for (float[] mix : shares) {
            s.flightCruise = mix[0]; s.flightDash = mix[1]; s.flightDive = mix[2]; s.flightBrake = mix[3]; s.flightLow = mix[4]; s.flightGlide = mix[5];
            for (float t = 0; t < 32; t += 2) {
                s.ageInTicks = t; s.wingClock = t * 1.3F;
                // the seat is on the shoulders, which rear back in a hover and lie level at speed: the rider rides them
                // up and forward as he sets off, never further than this from where a hover holds them
                near(rest, seat(model, s), .75, "the seat stays near flying " + Arrays.toString(mix) + " at " + t);
                root.getAllParts().forEach(p -> check(Float.isFinite(p.x + p.y + p.z + p.xRot + p.yRot + p.zRot), "finite flying pose"));
            }
        }
        reset(s);
        s.flightCruise = 1;
        Vec3 cruise = seat(model, s);
        for (float pitch : new float[]{-40, 30, 75}) for (float bank : new float[]{-50, 0, 50}) for (float roll = 0; roll <= 360; roll += 45) {
            s.flightPitch = pitch; s.flightBank = bank; s.swimRoll = roll;
            near(cruise, seat(model, s), .1, "the body turns about the seat (within the shoulders' own heave): pitch " + pitch + " bank " + bank + " roll " + roll);
        }
        var lean = NativeGroundModel.definitions().get(Constants.id("airdramon")).rider().lean();
        s.flightPitch = 40; s.flightBank = 30; s.swimRoll = 0;
        model.riderOffset(s);
        float[] tipped = model.riderLean(s);
        check(Math.abs(tipped[0] - 40 * lean[0]) < .01F && Math.abs(tipped[1] + 30 * lean[1]) < .01F, "the rider tips with the path and the bank, not with the shoulders' rearing");
        // every phase the game has still poses him (he is only ever FLYING, but a preview may ask)
        reset(s);
        for (FlightPhase phase : FlightPhase.values()) {
            s.flightPhase = phase; model.setupAnim(s);
            root.getAllParts().forEach(p -> check(Float.isFinite(p.x + p.y + p.z + p.xRot + p.yRot + p.zRot), "finite pose in " + phase));
        }
    }

    private static void face(NativeGroundModel model, ModelPart root, DigimonRenderState s, Map<String, List<String>> paths) {
        reset(s);
        ModelPart shut = part(root, paths.get("left_socket_most")), eye = part(root, paths.get("left_eye"));
        int shown = 0, hidden = 0;
        for (float t = 0; t < 240; t += .5F) {
            s.ageInTicks = t; model.setupAnim(s);
            if (shut.visible) shown++; else hidden++;
            check(eye.visible, "the body's own eye stays under a blink at " + t);
        }
        check(shown >= 4 && hidden > shown * 10, "he blinks in flight, briefly: shut " + shown + " of " + (shown + hidden) + " samples");
        s.flightPhase = FlightPhase.GROUNDED; s.ageInTicks = 0; model.setupAnim(s);
        for (var e : paths.entrySet()) if (e.getKey().contains("_socket_") || e.getKey().contains("_pupil_"))
            check(!part(root, e.getValue()).visible, "no painted sheet on the idle's first key: " + e.getKey());
    }

    private static ModelPart part(ModelPart root, List<String> path) {
        ModelPart p = root;
        for (String name : path) p = p.getChild(name);
        return p;
    }

    /** The joints of the chain, the tip's part (the first carried one) included, as drawn (blocks). */
    private static Vec3[] joints(ModelPart root, Map<String, List<String>> paths, TailChains.Tail tail, DigimonRenderState s) {
        var names = new ArrayList<>(tail.links());
        names.add(tail.carried().getFirst());
        Vec3[] at = new Vec3[names.size()];
        for (int k = 0; k < at.length; k++) at[k] = point(root, paths.get(names.get(k)), new Vec3(s.x, s.y, s.z), s.bodyRot);
        return at;
    }

    private static void chain(NativeGroundModel model, ModelPart root, DigimonRenderState s, Map<String, List<String>> paths, TailChains.Tail tail, double low, double high) {
        // each link's length at rest (blocks)
        reset(s);
        s.flightPhase = FlightPhase.GROUNDED;
        ModelPart frame = part(root, tail.path());
        int n = tail.links().size();
        double[] length = new double[n];
        double whole = 0;
        for (int k = 0; k < n; k++) {
            var a = frame.getChild(tail.links().get(k)).getInitialPose();
            var b = k + 1 < n ? frame.getChild(tail.links().get(k + 1)).getInitialPose() : null;
            float bx = b == null ? tail.tip().x : b.x(), by = b == null ? tail.tip().y : b.y(), bz = b == null ? tail.tip().z : b.z();
            length[k] = Math.sqrt((bx - a.x()) * (bx - a.x()) + (by - a.y()) * (by - a.y()) + (bz - a.z()) * (bz - a.z())) / 16 * SCALE;
            whole += length[k];
        }
        var first = frame.getChild(tail.carried().getFirst()).getInitialPose();
        check(Math.abs(first.x() - tail.tip().x) + Math.abs(first.y() - tail.tip().y) + Math.abs(first.z() - tail.tip().z) < .01, "the chain's tip is where the loop begins");
        reset(s);
        s.tails = new TailChains.State();
        float age = 0;
        double ground = high, lowest = Double.MAX_VALUE, settled = Double.MAX_VALUE, sharpest = 0, x = 0, z = 0, yaw = 0, speed = 0;
        // (ticks, the speed it comes to, degrees turned a tick, air under it, cruise, brake, low, roll through it)
        double[][] acts = {{120, 0, 0, high, 0, 0, 0, 0}, {40, .55, 0, high, 1, 0, 0, 0}, {60, .55, 0, high, 1, 0, 0, 0}, {45, .5, 8, high, 1, 0, 0, 0}, {30, .55, 0, high, 1, 0, 0, 1},
                {40, 0, 0, high, 0, 1, 0, 0}, {120, 0, 0, low, 0, 0, 1, 0}, {40, .55, -6, low + 1, 1, 0, 0, 0}};
        String[] names = {"hung in a hover", "setting off", "cruising", "a hard turn", "a barrel roll", "a flare", "the low hover", "a low turn"};
        for (int a = 0; a < acts.length; a++) {
            double[] act = acts[a];
            double bent = 0, least = Double.MAX_VALUE;
            for (int t = 0; t < act[0]; t++) for (int half = 0; half < 2; half++) {
                speed += (act[1] - speed) * .06;
                yaw += act[2] / 2;
                x += -Math.sin(Math.toRadians(yaw)) * speed / 2; z += Math.cos(Math.toRadians(yaw)) * speed / 2;
                age += .5F;
                s.x = x; s.z = z; s.y = 0; s.bodyRot = (float) yaw; s.ageInTicks = age; s.wingClock = age;
                // (the ground comes up under him no faster than he comes down to it)
                ground += Math.clamp(act[3] - ground, -.1, .1);
                s.flightGround = (float) ground; s.flightCruise = (float) Math.min(1, speed / .4); s.flightBrake = (float) act[5]; s.flightLow = (float) act[6];
                s.flightBank = (float) (-act[2] * 5); s.swimRoll = act[7] > 0 ? (float) Math.min(360, t * 360 / 14.0) % 360 : 0;
                model.setupAnim(s);
                Vec3[] at = joints(root, paths, tail, s);
                for (int k = 0; k < n; k++) {
                    double error = Math.abs(at[k].distanceTo(at[k + 1]) - length[k]);
                    worst = Math.max(worst, error); checks++;
                    if (error > .012) throw new AssertionError("link " + k + " keeps its length through " + names[a] + " at " + t + ": off by " + error);
                    check(Double.isFinite(at[k + 1].x + at[k + 1].y + at[k + 1].z), "finite chain");
                    lowest = Math.min(lowest, at[k + 1].y + ground);
                    if (t >= act[0] - 10) least = Math.min(least, at[k + 1].y + ground);
                    if (k > 0) {
                        Vec3 u = at[k].subtract(at[k - 1]).normalize(), v = at[k + 1].subtract(at[k]).normalize();
                        double angle = Math.toDegrees(Math.acos(Math.clamp(u.dot(v), -1, 1)));
                        sharpest = Math.max(sharpest, angle); bent = Math.max(bent, angle);
                    }
                }
            }
            Vec3[] at = joints(root, paths, tail, s);
            settled = Math.min(settled, least);
            if (a == 2) {
                // cruising, the body lies out behind the shoulders: its end most of its length straight back
                double back = -(at[n].z - at[0].z);
                check(back > whole * .85 && Math.abs(at[n].x - at[0].x) < .6, "the body streams out behind at speed: its end " + back + " of " + whole + " blocks back");
            }
            if (a == 0) check(at[0].y - at[5].y > 1, "holding still the body hangs under the shoulders: " + (at[0].y - at[5].y) + " blocks down by its sixth joint");
            Constants.LOG.info("Airdramon chain after {}: its end {} blocks behind, {} below its shoulders, lowest joint {} over the ground at its end ({} so far), sharpest bend {}", names[a],
                    String.format("%.2f", Math.hypot(at[n].x - at[0].x, at[n].z - at[0].z)), String.format("%.2f", at[0].y - at[n].y), String.format("%.2f", least), String.format("%.2f", lowest), String.format("%.1f", bent));
        }
        check(lowest > tail.hangs() * .8 - .02, "no joint ever nearer the ground than a share of its height: " + lowest);
        check(settled > tail.hangs() - .25, "settled, no joint nearer the ground than about " + tail.hangs() + " blocks: " + settled);
        check(sharpest < tail.bend() + 1.5, "no joint bent past its limit: " + sharpest + " of " + tail.bend());
    }
}
