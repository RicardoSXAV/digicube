package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.entity.BodyLightTrack;
import com.digicube.entity.BodyLightVolume;
import com.digicube.entity.MovingBlockLight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.HashMap;

/** Use a separate vanilla light engine on real chunks, just as a client receives its own copy of the world. */
final class BodyLightScenario {
    private BodyLightScenario() {}

    static void run(ServerLevel level) {
        var source = new BlockPos(94, 260, 104);
        var wall = source.west();
        var previous = level.getBlockState(wall);
        try {
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), 2);
            var engine = new LevelLightEngine(level.getChunkSource(), true, false);
            for (int x = 4; x <= 6; x++) for (int z = 5; z <= 7; z++) {
                level.getChunk(x, z);
                engine.updateSectionStatus(SectionPos.of(x, 16, z), false);
                engine.setLightEnabled(new ChunkPos(x, z), true);
            }
            var lights = MovingBlockLight.of(engine);
            var layer = engine.getLayerListener(LightLayer.BLOCK);
            var far = source.east(7);
            int lava = Blocks.LAVA.defaultBlockState().getLightEmission();
            lights.add(source, lava);
            lights.apply(engine);
            engine.runLightUpdates();
            int peak = layer.getLightValue(source), next = layer.getLightValue(source.east());
            int covered = layer.getLightValue(source.west(2));
            check(peak == 15 && next == 14 && covered <= 11 && layer.getLightValue(far) == 8,
                    "source/falloff/cover " + peak + "/" + next + "/" + covered + "/" + layer.getLightValue(far));
            lights.add(source, lava);
            lights.add(far, lava);
            lights.add(far, 7);
            lights.apply(engine);
            engine.runLightUpdates();
            check(layer.getLightValue(far) == lava && layer.getLightValue(source) == lava, "overlap");
            lights.add(far, lava);
            lights.apply(engine);
            engine.runLightUpdates();
            check(layer.getLightValue(source) == 8 && layer.getLightValue(far) == lava, "movement");
            lights.apply(engine);
            engine.runLightUpdates();
            check(layer.getLightValue(source) == 0 && layer.getLightValue(far) == 0, "residual light");
            check(level.getBlockState(source).isAir() && level.getBlockState(far).isAir(), "source blocks changed");
            var builder = new BodyLightVolume.Builder();
            var light = new BodyLightTrack();
            var center = Vec3.atCenterOf(source);
            light.move(builder, level.getChunkSource(), center, lava);
            check(light.current().cell(source) == peak && light.current().cell(far) == 8, "local reach");
            check(light.current().cell(wall) == 0 && light.current().cell(source.west(2)) == covered, "local occlusion");
            // A single cube leaves the corners open. Extend it past the sampled vertex on all sides.
            var panel = new HashMap<BlockPos, BlockState>();
            try {
                for (int y = -2; y < 2; y++) for (int z = -2; z < 2; z++) {
                    var tile = wall.offset(0, y, z);
                    panel.put(tile, level.getBlockState(tile));
                    level.setBlock(tile, Blocks.STONE.defaultBlockState(), 2);
                }
                light.clear();
                light.move(builder, level.getChunkSource(), center, lava);
                check(light.vertex(wall, 1) < covered, "wall transmitted direct light");
            } finally {
                panel.forEach((at, state) -> level.setBlock(at, state, 2));
            }
            int refreshes = 0;
            for (int i = 0; i < 60; i++) if (light.move(builder, level.getChunkSource(), center, lava)) refreshes++;
            check(refreshes == 6, "idle refreshes " + refreshes);
            check(light.current().cell(source.west(2)) == covered && light.vertex(wall, 1) > covered, "stale cover");
            light.move(builder, level.getChunkSource(), center.add(24, 0, 0), lava);
            check(light.vertex(source, 0) == 0, "teleport trail");
            light.clear();
            light.move(builder, level.getChunkSource(), center, lava);
            check(light.cell(source, 0) == peak, "slot reuse");
            flight(level, engine, builder);
            Constants.LOG.info("[scenario] PASS body_light_checks peak={} next={} covered={} removed=0 idleRefreshes={}",
                    peak, next, covered, refreshes);
        } catch (RuntimeException | AssertionError e) {
            Constants.LOG.error("[scenario] FAIL body_light_checks", e);
        } finally {
            level.setBlock(wall, previous, 2);
            level.getServer().halt(false);
        }
    }

    /** Fly the same low pass back and forth at cruise speed. No timing threshold depends on the host. */
    private static void flight(ServerLevel level, LevelLightEngine engine, BodyLightVolume.Builder builder) {
        var track = new BodyLightTrack();
        var old = MovingBlockLight.of(engine);
        var layer = engine.getLayerListener(LightLayer.BLOCK);
        var probe = new BlockPos(105, 258, 105);
        final int samples = 384, warmup = 192;
        long[] vanilla = new long[samples], local = new long[samples];
        int uploads = 0, formerly = 0, oldStep = 0;
        float last = 0, maxStep = 0;
        for (int t = -warmup; t < samples; t++) {
            double x = 95.25 + .72 * Math.abs(Math.floorMod(t, 24) - 12);
            var point = new Vec3(x, 260.65, 104.25);
            long start = System.nanoTime();
            old.add(BlockPos.containing(point), 15);
            old.apply(engine);
            engine.runLightUpdates();
            long middle = System.nanoTime();
            boolean changed = track.move(builder, level.getChunkSource(), point, 15);
            long end = System.nanoTime();
            int value = layer.getLightValue(probe);
            if (t >= 0) {
                vanilla[t] = middle - start;
                local[t] = end - middle;
                if (changed) uploads++;
                oldStep = Math.max(oldStep, Math.abs(value - formerly));
                check(value == track.current().cell(probe), "probe falloff at " + x);
                check(Math.abs(track.vertex(probe, 0) - last) < 1e-4, "tick seam at " + x);
                for (int frame = 1; frame <= 4; frame++) {
                    float next = track.vertex(probe, frame / 4f);
                    maxStep = Math.max(maxStep, Math.abs(next - last));
                    last = next;
                }
            } else last = track.vertex(probe, 1);
            formerly = value;
        }
        old.apply(engine);
        engine.runLightUpdates();
        check(oldStep == 1 && maxStep > .17 && maxStep < .181, "flight steps " + oldStep + "/" + maxStep);
        check(uploads == samples * 16 / 24, "field updates " + uploads);
        Arrays.sort(local);
        Arrays.sort(vanilla);
        Constants.LOG.info("[light] ticks={} frames={} peakStep={} smoothStep={} uploads={} vanillaMedianUs={} localMedianUs={} vanillaP95Us={} localP95Us={}",
                samples, samples * 4, oldStep, maxStep, uploads, vanilla[samples / 2] / 1000, local[samples / 2] / 1000,
                vanilla[samples * 95 / 100] / 1000, local[samples * 95 / 100] / 1000);
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new IllegalStateException(why);
    }
}
