package com.digicube.fabric.client.model;

import com.digicube.Constants;
import com.digicube.dev.SpeciesPreviews;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.entity.ai.FlightPhase;
import com.digicube.fabric.client.render.DigimonRenderState;
import com.digicube.fabric.client.render.FlightStrokes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3f;

import java.util.Set;

/** Run Birdramon's entire preview through the client's viewer, including blend-in and loop boundaries. */
public final class NativeBirdramonRegressionTest {
    private NativeBirdramonRegressionTest() {}

    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        DigimonSpeciesBootstrap.registerBuiltIn();
        var species = DigimonSpeciesBootstrap.bundled(Constants.id("birdramon"));
        var definition = NativeGroundModel.definitions().get(species.id());
        var root = definition.createLayer().bakeRoot();
        var model = new NativeGroundModel(root, definition);
        checkFire(root, model, NativeModelGeometry.mesh(definition.geometry()));
        var clips = new NativeAnimationSet(root, definition.animation());
        var tour = SpeciesPreviews.tours().get("birdramon");
        if (!clips.clipNames().stream().filter(n -> n.equals("idle") || n.startsWith("face_"))
                .collect(java.util.stream.Collectors.toSet()).equals(tour.keySet())) throw new AssertionError("Every expression belongs in the tour");
        var left = clips.partsNamed("eye_l_");
        var right = clips.partsNamed("eye_r_");
        var shut = clips.partsNamed("eye_l_shut").iterator().next();
        var jaw = clips.partsNamed("jaw").iterator().next();
        var state = new DigimonRenderState();
        state.modelScale = species.body().modelScale();
        int poses = 0;
        for (var entry : tour.entrySet()) {
            String name = entry.getKey();
            if (!clips.loops(name) || clips.length(name) != entry.getValue()) throw new AssertionError(name + " clock");
            boolean blink = false;
            float widest = 0;
            for (float t = 0; t <= entry.getValue() + 1; t += .25F) {
                state.ageInTicks = t + 24; // Start over a closed eye on the idle clock.
                state.viewedClip = name;
                state.viewedTick = t;
                model.setupAnim(state);
                if (visible(left) != 1 || visible(right) != 1) throw new AssertionError(name + " eye overlap or gap at " + t);
                if (t >= 2 && t < entry.getValue()) blink |= shut.visible;
                if (t == entry.getValue() && shut.visible) throw new AssertionError(name + " blink leaked into the loop");
                widest = Math.max(widest, jaw.xRot);
                for (var part : root.getAllParts()) {
                    if (!Float.isFinite(part.xRot + part.yRot + part.zRot)) throw new AssertionError(name + " rotation at " + t);
                }
                poses++;
            }
            if ((name.equals("idle") || name.equals("face_blink")) && !blink) throw new AssertionError(name + " never blinks");
            if (name.equals("face_call") && widest < .5F) throw new AssertionError("Call never opens the jaw");
        }
        state.viewedClip = null;
        state.isBeingRidden = true;
        var mount = species.body().mount().orElseThrow();
        state.mountAnchor = mount.seat();
        var flight = mount.flight();
        if (!definition.glow() || definition.blockLight() != 15) throw new AssertionError("Body light");
        float previousLens = 0;
        for (int i = 0; i <= 200; i++) {
            float lens = com.digicube.fabric.client.FlightFeel.featheredFov(i / 100., flight.cruiseSpeed(), flight.agility().maxSpeed());
            if (lens < previousLens || lens - previousLens > .0013F || (i == 0 && lens != 0)
                    || (i == 72 && Math.abs(lens - .047) > .001)) throw new AssertionError("Camera curve at " + i);
            previousLens = lens;
        }
        float last = 0;
        for (int i = 0; i <= 200; i++) {
            float amount = FlightStrokes.strength(i / 100., flight.cruiseSpeed(), flight.agility().maxSpeed());
            if (amount < last || amount > 1 || i < 45 && amount != 0) throw new AssertionError("Stroke intensity at " + i);
            last = amount;
        }
        if (last != 1) throw new AssertionError("Missing top speed strokes");
        var parts = NativeModelGeometry.mesh(definition.geometry()).parts();
        float maxOffset = 0, maxStep = 0;
        double worstSlide = 0;
        for (String name : new String[]{"walk", "run", "back", "left", "right", "pivot", "launch", "land",
                "hover", "low", "cruise", "climb", "dive", "roll",
                "meteor_wing", "fire_flap", "meteor_wing_air", "fire_flap_air", "meteor_wing_dive", "fire_flap_dive", "fire_flap_down", "fire_flap_down_air"}) {
            net.minecraft.world.phys.Vec3 prev = null;
            Vector3f plant = null;
            for (int i = 0; i <= 120; i++) {
                float t = i * .25F;
                var s = new DigimonRenderState();
                s.ageInTicks = 8 + t;
                s.modelScale = state.modelScale;
                s.mountAnchor = state.mountAnchor;
                s.isBeingRidden = true;
                s.flightPhase = FlightPhase.FLYING;
                s.wingClock = t;
                s.flightGround = 12;
                switch (name) {
                    case "walk", "run", "back", "left", "right", "pivot" -> {
                        s.flightPhase = FlightPhase.GROUNDED;
                        s.groundAnimationPhase = t;
                        s.groundAnimationAmount = 1;
                        s.groundRunAmount = name.equals("run") ? 1 : 0;
                        s.pivotTurn = name.equals("pivot") ? 1 : 0;
                        int direction = switch (name) { case "back" -> 1; case "left" -> 2; case "right" -> 3; default -> 0; };
                        s.gaitShares[0] = 0;
                        s.gaitShares[direction] = 1;
                    }
                    case "meteor_wing", "fire_flap", "meteor_wing_air", "fire_flap_air", "meteor_wing_dive", "fire_flap_dive", "fire_flap_down", "fire_flap_down_air" -> {
                        var move = species.attacks().get(name.startsWith("meteor") ? 0 : 1);
                        s.attackAir = name.endsWith("_air") || name.endsWith("_dive");
                        s.flightPhase = s.attackAir ? FlightPhase.FLYING : FlightPhase.GROUNDED;
                        s.attackAnimationName = move.animationName(false);
                        s.attackDefinition = move;
                        if (name.contains("_down")) s.wingStroke = com.digicube.entity.WingStroke.DOWN;
                        if (name.endsWith("_dive")) s.wingStroke = com.digicube.entity.WingStroke.DIVE;
                        String clip = s.wingWave() ? s.wingStroke.clip(s.attackAir) : s.attackAnimationName + (s.attackAir ? "_air" : "");
                        if (clips.length(clip) != move.durationTicks() || clips.loops(clip)) throw new AssertionError(clip);
                        if (t > move.durationTicks()) continue;
                        s.attackAnimation.start(8);
                        if (name.endsWith("_dive")) {
                            s.flightDive = 1;
                            s.flightPitch = 54;
                            s.flightBank = 16;
                        } else if (s.attackAir) s.flightLow = 1;
                        model.wingTips(s);
                        for (float value : s.wingTips) if (!Float.isFinite(value)) throw new AssertionError(name + " primaries");
                        if (t == move.hitTick() && (jaw.xRot < .15 || Math.abs(s.wingTips[9] - s.wingTips[21]) < 9))
                            throw new AssertionError(name + " missing stroke " + jaw.xRot);
                    }
                    case "launch" -> {
                        if (t < flight.takeoffTicks()) s.flightPhase = FlightPhase.TAKEOFF;
                        s.flightPhaseTime = t;
                        s.wingClock = Math.max(0, t - flight.liftTick()) * 1.25F;
                        s.flightLow = Math.clamp((18 - t) / 8, 0, 1);
                        s.flightPower = 1;
                    }
                    case "land" -> {
                        s.flightPhase = t < 10 ? FlightPhase.APPROACH : t < 10 + flight.landingTicks()
                                ? FlightPhase.LANDING : FlightPhase.GROUNDED;
                        s.flightPhaseTime = Math.max(0, t - 10);
                        s.flightLandingProgress = Math.min(t / 10, 1);
                        s.flightLow = 1;
                    }
                    case "low" -> s.flightLow = 1;
                    case "cruise" -> s.flightCruise = s.flightGlide = 1;
                    case "dive" -> { s.flightDive = 1; s.flightPitch = 70; }
                    case "climb" -> { s.flightPower = 1; s.flightCruise = 1; s.flightPitch = -38; }
                    case "roll" -> {
                        float u = Math.min(t / flight.agility().rollTicks(), 1);
                        s.swimRoll = 360 * u * u * (3 - 2 * u);
                        s.flightCruise = 1;
                        s.flightPitch = 25;
                    }
                }
                var offset = model.riderOffset(s);
                if (s.groundAnimationAmount == 1 && t <= (name.equals("run") ? 7.25F : 11.75F)) {
                    var stack = new PoseStack();
                    var part = root;
                    for (String joint : new String[]{"root", "waist", "thigh_l", "hock_l", "shank_l", "foot_l"}) {
                        part = part.getChild(joint);
                        part.translateAndRotate(stack);
                    }
                    var toe = stack.last().pose().transformPosition(0, .8F, -1.125F, new Vector3f()).mul(s.modelScale);
                    var gait = species.locomotion().groundGait();
                    double unit = s.modelScale * t / gait.cycleTicks();
                    switch (name) {
                        case "pivot" -> toe.rotateY((float) (unit * gait.pivotStride() / gait.pivotReach()));
                        case "left", "right" -> toe.x += (float) ((name.equals("left") ? 1 : -1) * unit * gait.sideStride());
                        case "back" -> toe.z += (float) (unit * gait.backStride());
                        default -> toe.z -= (float) (unit * (name.equals("run") ? gait.runStride() : gait.stride()));
                    }
                    if (plant == null) plant = toe;
                    worstSlide = Math.max(worstSlide, plant.distance(toe));
                    if (worstSlide > .01) throw new AssertionError(name + " planted toe moved " + worstSlide + " at " + t);
                }
                var lean = model.riderLean(s);
                if (name.equals("roll") && (Math.abs(lean[1] + s.swimRoll) > .01 || model.riderYaw(s) != 0))
                    throw new AssertionError("Roll lost the rider at " + t);
                if (visible(left) != 1 || visible(right) != 1) throw new AssertionError("Moving eye " + name + " " + t);
                if (prev != null) maxStep = Math.max(maxStep, (float) offset.distanceTo(prev));
                prev = offset;
                maxOffset = Math.max(maxOffset, (float) offset.length());
                if (offset.length() > .45 || !Double.isFinite(offset.length())) throw new AssertionError(name + " seat " + t + " " + offset);
                if (s.flightPhase == FlightPhase.GROUNDED || name.equals("low") || name.equals("land") || name.endsWith("_air")) {
                    for (var part : parts) {
                        if (!part.name().startsWith("wing_")) continue;
                        ModelPart joint = root;
                        var stack = new PoseStack();
                        joint.translateAndRotate(stack);
                        for (String segment : part.path()) {
                            joint = joint.getChild(segment);
                            joint.translateAndRotate(stack);
                        }
                        var p = new Vector3f();
                        for (var quad : part.quads()) for (var v : quad.vertices()) {
                            stack.last().pose().transformPosition(v[0] / 16, v[1] / 16, v[2] / 16, p);
                            if (p.y > 1.501F) throw new AssertionError(name + " wing intersects floor " + t + " " + p);
                        }
                    }
                }
                poses++;
            }
        }
        if (maxStep > .09F) throw new AssertionError("Quarter-tick seat jump " + maxStep);
        Constants.LOG.info("Birdramon native checks passed with {} clips, {} poses, seat offset {}, max step {} and toe drift {}.",
                clips.clipNames().size(), poses, maxOffset, maxStep, worstSlide);
    }

    private static void checkFire(ModelPart root, NativeGroundModel model, NativeModelGeometry.Mesh mesh) {
        var grid = mesh.cycle();
        if (grid == null || grid.rows() * grid.columns() < 2) throw new AssertionError("Missing animated fire");
        record Sample(String path, ModelPart.Cube cube, ModelPart.Polygon original) {}
        var faces = new java.util.ArrayList<Sample>();
        root.visit(new PoseStack(), (pose, path, index, cube) -> faces.add(new Sample(path, cube, cube.polygons[0])));
        var state = new DigimonRenderState();
        state.modelScale = .4F;
        int count = grid.columns() * grid.rows();
        float top = (float) grid.top() / mesh.textureHeight();
        float du = 1F / grid.columns(), dv = (1 - top) / grid.rows();
        var moving = new java.util.HashSet<String>();
        for (int i = 0; i <= count; i++) {
            state.ageInTicks = (i + .5F) * grid.ticks();
            for (int seed : new int[]{0, 7, 0}) {
                state.seed = seed;
                model.setupAnim(state);
                for (var face : faces) {
                    var base = face.original().vertices();
                    var now = face.cube().polygons[0];
                    float centerU = 0, centerV = 0;
                    for (var p : base) { centerU += p.u() / 4; centerV += p.v() / 4; }
                    if (centerV < top || (i + seed) % count == 0) {
                        if (now != face.original()) throw new AssertionError("Lost original surface " + face.path());
                        continue;
                    }
                    String part = face.path().substring(face.path().lastIndexOf('/') + 1);
                    if (part.startsWith("eye_") || part.startsWith("foot_") || part.equals("jaw"))
                        throw new AssertionError("Fire outside the plumage " + part);
                    moving.add(part);
                    int x = (int) (centerU / du), y = (int) ((centerV - top) / dv);
                    int frame = (y * grid.columns() + x + i + seed) % count;
                    for (int corner = 0; corner < 4; corner++) {
                        var a = base[corner];
                        var b = now.vertices()[corner];
                        if (a.x() != b.x() || a.y() != b.y() || a.z() != b.z()
                                || Math.abs(b.u() - a.u() - (frame % grid.columns() - x) * du) > 1e-6F
                                || Math.abs(b.v() - a.v() - (frame / grid.columns() - y) * dv) > 1e-6F)
                            throw new AssertionError("Fire changed position or sampled another patch " + part);
                    }
                }
            }
        }
        if (!moving.containsAll(Set.of("chest", "plume_l", "plume_r", "wing_d_l", "wing_d_r", "tail_tip")))
            throw new AssertionError("Incomplete fire regions " + moving);
        Constants.LOG.info("Birdramon fire passed with {} frames on {} parts, interleaved across two bodies.", count, moving.size());
    }

    private static long visible(Set<ModelPart> parts) {
        return parts.stream().filter(part -> part.visible).count();
    }
}
