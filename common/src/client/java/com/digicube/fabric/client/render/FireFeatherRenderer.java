package com.digicube.fabric.client.render;

import com.digicube.Constants;
import com.digicube.entity.FireFeatherEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static com.digicube.entity.FireFeatherEntity.*;

/** Hot leading edge, two vanes around the shaft, sparks at the open ends. All distances are in blocks. */
public final class FireFeatherRenderer extends EntityRenderer<FireFeatherEntity, FireFeatherRenderer.State> {
    private static final Identifier ATLAS = Constants.id("textures/entity/projectile/fire_feather.png");
    private static final Vec3 UP = new Vec3(0, 1, 0);

    public static final class State extends EntityRenderState {
        Phase phase;
        float t, lean;
        int seed, open;
        Vec3 motion;
        Front front;
    }

    public FireFeatherRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public State createRenderState() { return new State(); }
    @Override protected AABB getBoundingBoxForCulling(FireFeatherEntity f) {
        return f.getBoundingBox().inflate(f.phase() == Phase.WAVE ? RADIUS + 1 : 2);
    }

    @Override public void extractRenderState(FireFeatherEntity f, State s, float partial) {
        super.extractRenderState(f, s, partial);
        s.phase = f.phase();
        s.t = f.age() + partial;
        s.lean = f.lean();
        s.motion = f.getDeltaMovement();
        s.front = s.phase == Phase.WAVE ? f.front() : null;
        s.seed = f.getId();
        s.open = f.openSectors();
    }

    @Override public void submit(State s, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
        float t = s.t, lean = s.lean;
        int seed = s.seed, open = s.open;
        var phase = s.phase;
        var motion = s.motion;
        var front = s.front;
        collector.submitCustomGeometry(stack, SolidGlow.type(ATLAS), (pose, vertices) -> {
            var art = new Paint(pose, vertices);
            int frame = (int) (t * .8F) + seed;
            switch (phase) {
                case WAVE -> art.front(t, open, front);
                case BURST -> art.pop(t, seed);
                case PLANTED -> {
                    double scale = Math.clamp((LIFE - t) / 16, 0, 1);
                    double angle = lean + .12 * Math.sin(t * .36 + seed);
                    Vec3 axis = new Vec3(-.43 * Math.sin(angle), 1, -.43 * Math.cos(angle)).normalize();
                    art.plume(Vec3.ZERO, axis, 1.18 * scale, angle, 1, frame / 2);
                    double drift = ((t + seed) % 17) / 17;
                    art.spark(axis.scale(.82 * scale).add(.14 * Math.sin(t * .22), drift * .6, 0), .17 * scale * (1 - drift), frame);
                }
                case FALLING -> {
                    Vec3 trail = motion.lengthSqr() < .001 ? UP : motion.normalize().reverse();
                    art.plume(trail.scale(-.14), trail, 1.62, seed + t * .28, 0, frame);
                    art.spark(trail.scale(1.68).add(0, .035 * Math.sin(seed + t), 0), .15, frame);
                }
            }
        });
    }

    /** Bright points ride actual wrist and primary joints, drawing in toward the release along the downstroke. */
    static void gather(DigimonRenderState s, float tick, PoseStack stack, SubmitNodeCollector collector) {
        boolean volley = s.attackDefinition.isRanged();
        float left = s.attackDefinition.hitTick() - tick;
        float yaw = -s.bodyRot * Mth.DEG_TO_RAD;
        float[] joints = s.wingTips.clone();
        boolean thrust = s.wingWave() && s.wingStroke == com.digicube.entity.WingStroke.DIVE;
        float time = s.ageInTicks;
        Vec3 exhaust = s.airflow.lengthSqr() > .01 ? s.airflow.normalize().reverse() : UP;
        collector.submitCustomGeometry(stack, SolidGlow.type(ATLAS), (pose, vertices) -> {
            var art = new Paint(pose, vertices);
            for (int i = 0; i < 8; i++) {
                int j = i * 3, index = i % 4;
                float scale = Math.clamp((tick - 3 - index * .55F) / 2, 0, 1) * Math.clamp(left + 1, 0, 1);
                Vec3 at = new Vec3(joints[j], joints[j + 1], joints[j + 2]);
                if (thrust && index == 3 && tick < 9) {
                    double burn = Math.clamp((tick - 1) / 3, 0, 1) * Math.clamp((9 - tick) / 3, 0, 1);
                    Vec3 nozzle = at.yRot(yaw);
                    Vec3 jet = exhaust.add(new Vec3(i < 4 ? -.12 : .12, 0, 0).yRot(yaw)).normalize();
                    double length = burn * (3.6 + .24 * Math.sin(time * 1.8 + i));
                    art.plume(nozzle, jet, length, .4 + i, 5, (int) time);
                    art.spark(nozzle.add(jet.scale(length + .27)), .3 * burn, (int) time + i);
                }
                if (scale <= 0) continue;
                if (volley) {
                    double meet = Math.clamp(1 - left / 2.8, 0, 1);
                    Vec3 launch = new Vec3((i < 4 ? -1 : 1) * (.12 + .19 * index), 2.07 + .055 * index, .15);
                    at = at.lerp(launch, meet * meet);
                }
                art.spark(at.yRot(yaw), (volley ? .91 : .54) * scale, (int) tick + index);
            }
        });
    }

    private record Paint(PoseStack.Pose pose, VertexConsumer vertices) {
        void plume(Vec3 tip, Vec3 axis, double length, double spin, int row, int frame) {
            Vec3 across = axis.cross(Math.abs(axis.y) > .94 ? new Vec3(1, 0, 0) : UP).normalize();
            Vec3 over = axis.cross(across);
            Vec3 side = across.scale(Math.cos(spin)).add(over.scale(Math.sin(spin)));
            Vec3 center = tip.add(axis.scale(length * .5));
            Vec3 half = axis.scale(length * .5);
            plane(center, side.scale(length * .33), half, row, frame);
            plane(center, axis.cross(side).scale(length * .22), half, row, frame + 1);
            if (row == 0) plane(tip.add(axis.scale(.24)), side.scale(.24), axis.cross(side).scale(.24), 2, 0);
        }

        void spark(Vec3 at, double size, int frame) {
            Vec3 up = UP.scale(size * .5);
            plane(at, new Vec3(size * .5, 0, 0), up, 4, frame);
            plane(at, new Vec3(0, 0, size * .5), up, 4, frame);
        }

        void pop(float age, int seed) {
            double p = Math.min(1, age / BURST_TICKS);
            double w = .45 + 1.04 * Math.sqrt(p);
            for (int i = 0; i < 3; i++) {
                Vec3 right = new Vec3(w, 0, 0).yRot(seed + i * Mth.PI / 3);
                plane(UP.scale(.2 + .58 * p), right, UP.scale(w * .88), 2, Math.min(3, (int) (p * 4)));
            }
            for (int i = 0; i < 6; i++) {
                Vec3 at = new Vec3(1.72 * p, p * (2.2 + (i & 1) - 1.65 * p), 0).yRot(seed + i * Mth.PI / 3);
                spark(at, .31 * (1 - p), i);
            }
        }

        void front(float age, int open, Front front) {
            double p = Math.min(1, age / WAVE_TICKS), r = p * RADIUS;
            double strength = Math.min(1, 4 * (1 - p));
            for (int i = 0; i < 32; i++) {
                if ((open & 1 << i) == 0) continue;
                Vec3 out = front.ray(i);
                if (!front.ring()) {
                    // Two broken arcs travel on the same rays as the server's occlusion tests.
                    Vec3 tangent = i == 0 ? front.right() : front.axis().cross(out).normalize();
                    Vec3 radial = out.cross(tangent);
                    double h = strength * (i == 0 ? .64 : i < 12 ? .34 : .53);
                    Vec3 at = out.scale(r);
                    plane(at, tangent.scale(.14 * r), radial.scale(h).add(out.scale(-.28)), 3, i + (int) age);
                    if (i >= 12) plane(at, tangent.scale(.135 * r), out.scale(-.48 * strength), 3, i);
                    if (i % 3 == 0) spark(at.add(out.scale(.2)), strength * .26, i);
                    continue;
                }
                Vec3 along = out.cross(UP).scale(.101 * r);
                double h = strength * (.48 + .19 * Math.sin(i * 1.41 + age * .92));
                Vec3 base = out.scale(r).add(0, -.28, 0);
                plane(base.add(0, h, 0), along, UP.scale(h).add(out.scale(-.29)), 3, i + (int) age);
                plane(base, along, out.scale(-.53 * strength), 3, i + (int) age);
                if (i % 3 == 0) spark(base.add(0, h * 2.4, 0), strength * .27, i);
            }
        }

        void plane(Vec3 center, Vec3 right, Vec3 up, int row, int frame) {
            float u = (frame & 3) * .25F, v = row / 6F, bottom = (row + 1) / 6F;
            Vec3 a = center.subtract(right).subtract(up), b = center.add(right).subtract(up);
            Vec3 c = center.add(right).add(up), d = center.subtract(right).add(up);
            for (int face = 0; face < 2; face++) {
                vertex(a, u, bottom);
                if (face == 0) vertex(b, u + .25F, bottom); else vertex(d, u, v);
                vertex(c, u + .25F, v);
                if (face == 0) vertex(d, u, v); else vertex(b, u + .25F, bottom);
            }
        }

        void vertex(Vec3 p, float u, float v) {
            vertices.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(-1).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
        }
    }
}
