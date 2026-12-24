package com.digicube.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.phys.Vec3;

/** Two visibility samples follow one body. Positions between them retain their sub-block precision. */
public final class BodyLightTrack {
    private final BodyLightVolume[] fields = {new BodyLightVolume(), new BodyLightVolume()};
    private int row, previousRow, age, strength;
    private Vec3 start, end;

    public int row() { return row; }
    public int previousRow() { return previousRow; }
    public BodyLightVolume current() { return fields[row]; }
    public BodyLightVolume previous() { return fields[previousRow]; }
    public int strength() { return strength; }
    public Vec3 center(float partial) { return start.lerp(end, partial); }

    public void clear() { end = null; }

    /** Return true only when the current texture needs uploading. Refresh cover twice a second at rest. */
    public boolean move(BodyLightVolume.Builder builder, ChunkSource chunks, Vec3 point, int emission) {
        boolean jump = end == null || end.distanceToSqr(point) > 16 || emission != strength;
        start = jump ? point : end;
        end = point;
        strength = emission;
        previousRow = row;
        var at = BlockPos.containing(point);
        if (!jump && current().matches(at, emission) && ++age < 10) return false;
        age = 0;
        row ^= 1;
        builder.build(current(), chunks, at, emission);
        if (jump) previousRow = row;
        return true;
    }

    /** CPU reference for the terrain vertex program, including the two independently anchored cover maps. */
    public float vertex(BlockPos at, float partial) {
        Vec3 point = center(partial);
        double distance = Math.abs(at.getX() - point.x) + Math.abs(at.getY() - point.y) + Math.abs(at.getZ() - point.z);
        float limit = Mth.lerp(partial, previous().limit(at), current().limit(at));
        return Math.min(limit, (float) Math.max(0, strength - distance));
    }

    public float cell(BlockPos at, float partial) {
        return Mth.lerp(partial, previous().cell(at), current().cell(at));
    }
}
