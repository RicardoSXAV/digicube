package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.client.ClientScenarioRun;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.render.BodyLights;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.GpuQueryPool;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.util.Arrays;

/** Unattended terrain binding check. Uses the disposable scenes level, with no camera or input changes. */
public final class BodyLightScene {
    private static final boolean ENABLED = "body_light_checks".equals(System.getenv("DIGICUBE_CLIENT_SCENARIO"))
            && ClientScenarioRun.active();
    private boolean created, finished;
    private int ticks, passes, mask, steps;
    private DigimonEntity bird;
    private static final int WARMUP = 24, SAMPLES = 128;
    private GpuQueryPool queries;
    private int frame = -WARMUP;
    private boolean timing;

    public static BodyLightScene create() { return ENABLED ? new BodyLightScene() : null; }

    // Interleave the original and lit main passes in pairs. Read timestamps only after the bird leaves.
    public boolean beginFrame() {
        if (frame >= SAMPLES || finished) return true;
        if (frame < 0) {
            frame++;
            return true;
        }
        var device = RenderSystem.getDevice();
        if (queries == null) queries = device.createTimestampQueryPool(2 * SAMPLES);
        device.createCommandEncoder().writeTimestamp(queries, 2 * frame);
        timing = true;
        return lit(frame);
    }

    private static boolean lit(int index) { return index % 4 == 1 || index % 4 == 2; }

    public void endFrame() {
        if (!timing) return;
        RenderSystem.getDevice().createCommandEncoder().writeTimestamp(queries, 2 * frame + 1);
        frame++;
        timing = false;
    }

    private void reportTimes() {
        if (queries == null) return;
        double micros = RenderSystem.getDevice().getDeviceInfo().timestampPeriod() / 1000.0;
        long[] base = new long[SAMPLES / 2], light = new long[SAMPLES / 2];
        int a = 0, b = 0;
        for (int i = 0; i < frame; i++) {
            var start = queries.getValue(2 * i);
            var end = queries.getValue(2 * i + 1);
            if (start.isEmpty() || end.isEmpty()) continue;
            long duration = Math.round((end.getAsLong() - start.getAsLong()) * micros);
            if (lit(i)) light[b++] = duration;
            else base[a++] = duration;
        }
        queries.close();
        Arrays.sort(base, 0, a);
        Arrays.sort(light, 0, b);
        Constants.LOG.info("[light] GPU main pass frames={}/{} baseMedianUs={} litMedianUs={} baseP95Us={} litP95Us={}",
                a, b, base[a / 2], light[b / 2], base[a * 95 / 100], light[b * 95 / 100]);
    }

    public void bound(RenderPipeline layer) {
        if (layer == RenderPipelines.SOLID_TERRAIN) { mask |= 1; passes++; }
        if (layer == RenderPipelines.CUTOUT_TERRAIN) mask |= 2;
        if (layer == RenderPipelines.TRANSLUCENT_TERRAIN) mask |= 4;
    }

    public void tick(Minecraft client) {
        if (finished) return;
        if (++ticks > 2400) {
            finish(client, false);
            return;
        }
        if (!created) {
            if (!client.isGameLoadFinished() || client.gui.overlay() != null || client.gui.screen() == null) return;
            try {
                SceneWorld.create(client);
                created = true;
            } catch (IOException e) {
                throw new IllegalStateException("Could not start the lighting check", e);
            }
            return;
        }
        if (!SceneWorld.joined(client)) return;
        var server = client.getSingleplayerServer();
        int step = steps++;
        if (step == 0) {
            server.execute(() -> {
                SceneWorld.stage(server);
                var level = server.overworld();
                level.dimensionType().defaultClock().ifPresent(clock -> server.clockManager().setTotalTicks(clock, 18000L));
                var species = DigimonSpeciesRegistry.getOrThrow(Constants.id("birdramon"));
                bird = DigimonEntity.spawnWild(level, species, 20, new Vec3(-4.5, SceneWorld.Y + 2, 6.5));
                bird.setNoAi(true);
                bird.setNoGravity(true);
            });
        } else if (step < 136) {
            server.execute(() -> bird.setPos(-4.5 + .35 * (28 - Math.abs(step % 56 - 28)), SceneWorld.Y + 2, 6.5));
        } else if (step == 136) {
            server.execute(() -> bird.discard());
        } else if (step >= 145) {
            int residual = BodyLights.get().illuminate(0, new BlockPos(3, (int) SceneWorld.Y + 3, 6), 1);
            finish(client, passes >= 3 && mask == 7 && residual == 0);
        }
    }

    private void finish(Minecraft client, boolean passed) {
        finished = true;
        reportTimes();
        Constants.LOG.info("[client-scenario] {} body_light_checks frames={} layers={} ticks={}",
                passed ? "PASS" : "FAIL", passes, mask, steps);
        client.stop();
    }
}
