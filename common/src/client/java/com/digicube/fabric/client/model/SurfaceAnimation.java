package com.digicube.fabric.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;

import java.util.ArrayList;

/** A texture cycle on selected faces of a native body. All frames share one draw and one texture. */
final class SurfaceAnimation {
    private record Face(ModelPart.Cube cube, ModelPart.Polygon[] frames) {}

    private final int ticks, count;
    private final Face[] faces;
    private int shown;

    static SurfaceAnimation bind(ModelPart root, NativeModelGeometry.Mesh mesh) {
        return mesh.cycle() == null ? null : new SurfaceAnimation(root, mesh);
    }

    private SurfaceAnimation(ModelPart root, NativeModelGeometry.Mesh mesh) {
        var grid = mesh.cycle();
        ticks = grid.ticks();
        count = grid.columns() * grid.rows();
        float start = (float) grid.top() / mesh.textureHeight();
        float du = 1F / grid.columns(), dv = (1 - start) / grid.rows();
        var animated = new ArrayList<Face>();
        root.visit(new PoseStack(), (pose, path, index, cube) -> {
            var original = cube.polygons[0];
            float min = 1, max = 0, left = 1, right = 0;
            for (var vertex : original.vertices()) {
                min = Math.min(min, vertex.v());
                max = Math.max(max, vertex.v());
                left = Math.min(left, vertex.u());
                right = Math.max(right, vertex.u());
            }
            if (max <= start + 1e-6F) return;
            // The tile containing the face sets its phase, so paired surfaces can share art without moving in sync.
            int column = (int) ((left + right) * .5F / du);
            int row = (int) (((min + max) * .5F - start) / dv);
            if (column < 0 || column >= grid.columns() || row < 0 || row >= grid.rows()
                    || left < column * du - 1e-6F || right > (column + 1) * du + 1e-6F
                    || min < start + row * dv - 1e-6F || max > start + (row + 1) * dv + 1e-6F)
                throw new IllegalArgumentException("Native face crosses texture tiles at " + path + "#" + index);
            var frames = new ModelPart.Polygon[count];
            frames[0] = original;
            for (int frame = 1; frame < count; frame++) {
                int tile = (row * grid.columns() + column + frame) % count;
                float u = (tile % grid.columns() - column) * du, v = (tile / grid.columns() - row) * dv;
                var vertices = new ModelPart.Vertex[4];
                for (int i = 0; i < 4; i++) {
                    var point = original.vertices()[i];
                    vertices[i] = point.remap(point.u() + u, point.v() + v);
                }
                frames[frame] = new ModelPart.Polygon(vertices, original.normal());
            }
            animated.add(new Face(cube, frames));
        });
        faces = animated.toArray(Face[]::new);
    }

    /** The model may pose several individuals in a frame. Always resolve the phase from the current one. */
    void show(float age, int seed) {
        int frame = Math.floorMod((int) Math.floor(age / ticks) + Math.floorMod(seed, count), count);
        if (frame == shown) return;
        for (Face face : faces) face.cube.polygons[0] = face.frames[frame];
        shown = frame;
    }
}
