package com.digicube.fabric.client.render;

import com.digicube.Constants;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ai.FlightPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** Thin broken strokes sweep past the shoulders. Each travels with distance, including between ticks. */
public final class FlightStrokes {
    private static final Identifier BRUSH = Constants.id("textures/effect/birdramon.png");

    private FlightStrokes() {}

    record Frame(Vec3 path, double distance, float strength) {}

    /** Fade in just below cruise, then grow through boost to terminal speed. */
    public static float strength(double speed, double cruise, double top) {
        double x = Math.clamp((speed - cruise * .70) / (top - cruise * .70), 0, 1);
        return (float) (x * (2 - x));
    }

    static Frame extract(DigimonEntity entity, float partial) {
        var mount = entity.aerialMount();
        if (mount == null || !mount.feathered() || entity.isGuiPreview() || entity.getFlightPhase() != FlightPhase.FLYING)
            return null;
        var look = entity.flightLook();
        float amount = strength(look.speed(partial), mount.cruiseSpeed(), mount.agility().maxSpeed());
        if (amount < .04F) return null;
        Vec3 velocity = look.airflow(partial);
        return velocity.lengthSqr() < .01 ? null : new Frame(velocity.normalize(), look.flightDistance(partial), amount);
    }

    static void submit(DigimonRenderState s, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
        var frame = s.flightStrokes;
        if (frame == null || s.isInvisible) return;
        Vec3 eye = camera.pos.subtract(s.x, s.y, s.z);
        Vec3 along = frame.path();
        Vec3 across = new Vec3(along.z, 0, -along.x).normalize();
        if (across.lengthSqr() < .5) return;
        Vec3 up = along.cross(across);
        double roll = Math.toRadians(s.flightBank + s.swimRoll);
        Vec3 span = across.scale(Math.cos(roll)).subtract(up.scale(Math.sin(roll)));
        Vec3 normal = up.scale(Math.cos(roll)).add(across.scale(Math.sin(roll)));
        double scale = s.modelScale / .4;
        Vec3 origin = new Vec3(0, 2.45 * scale, 0);
        double reach = scale * (1 - .37 * s.flightDive);
        collector.submitCustomGeometry(stack, RenderTypes.entityTranslucent(BRUSH), (pose, vertices) -> {
            for (int i = 0; i < 10; i++) {
                int lane = i / 2;
                double intensity = Math.clamp((frame.strength() - lane * .145) * 1.75, 0, 1);
                if (intensity <= 0) break;
                double cycle = frame.distance() / (8.5 + .61 * i) + i * .618;
                double t = cycle - Math.floor(cycle);
                double life = Math.sin(Math.PI * t);
                double side = (i % 2 == 0 ? 1 : -1) * (1.56 + .61 * lane + .22 * life);
                double vertical = switch (lane) {
                    case 0 -> .68;
                    case 1 -> -.54;
                    case 2 -> 1.15;
                    case 3 -> .09;
                    default -> -.95;
                };
                Vec3 head = origin.add(span.scale(side * reach)).add(normal.scale(vertical * scale))
                        .add(along.scale((4.6 - 9.2 * t) * scale));
                double length = (.86 + 3.86 * frame.strength()) * (.66 + .34 * life) * scale;
                Vec3 tail = head.subtract(along.scale(length)).add(span.scale(side * .07 * life));
                Vec3 width = tail.subtract(head).cross(eye.subtract(head)).normalize()
                        .scale((.023 + .043 * intensity) * scale);
                int alpha = (int) (185 * frame.strength() * intensity * life);
                if (alpha < 6) continue;
                int color = alpha << 24 | 0xFFFFFF;
                Vec3 end = width.scale(.27);
                vertex(pose, vertices, head.subtract(width), color, 0, 0);
                vertex(pose, vertices, head.add(width), color, 0, 1);
                vertex(pose, vertices, tail.add(end), color, 1, 1);
                vertex(pose, vertices, tail.subtract(end), color, 1, 0);
            }
        });
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, Vec3 point, int color, float u, float v) {
        var p = pose.pose().transformPosition((float) point.x, (float) point.y, (float) point.z, new org.joml.Vector3f());
        vertices.addVertex(p.x, p.y, p.z, color, u, v, OverlayTexture.NO_OVERLAY, 15728880, 0, 1, 0);
    }
}
