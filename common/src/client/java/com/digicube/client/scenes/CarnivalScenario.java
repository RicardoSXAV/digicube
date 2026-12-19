package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.digimon.CounterAttacks;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.ExposedMark;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.ai.DigimonMoveControl;
import com.digicube.platform.Services;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Development film of the real casts. The server steps once only after all three cameras have read the same tick. */
public final class CarnivalScenario {
    private static final boolean ENABLED = "carnival".equals(System.getenv("DIGICUBE_CLIENT_SCENARIO"));
    private static final int SAMPLES = "60".equals(System.getenv("DIGICUBE_CARNIVAL_FPS")) ? 3 : 1;
    private static final Vec3 START = new Vec3(SceneWorld.X, SceneWorld.Y, SceneWorld.Z + 4);
    private static final int LEAD = 8;
    private record Take(String name, int beats, double distance, int duration, int hits, int left, String clip) {}
    private static final List<Take> TAKES = List.of(
            new Take("trip", 0, 1.64, 67, 0, 0, "counter_slap_stumble"),
            new Take("footwork", 2, 1.42, 68, 0, 2, ""),
            new Take("jab", 0, 2.9, 26, 1, 1, "tropical_beak_jab"),
            new Take("samba", 1, 1.31, 43, 2, 3, "tropical_beak_samba"),
            new Take("mirror", 2, 1.31, 34, 2, 3, "tropical_beak_samba_mirrored"),
            new Take("drop", 3, 1.44, 52, 3, 0, "tropical_beak_drop"),
            new Take("answer", 0, 1.39, 52, 1, 3, "counter_slap_hit"));
    private record Camera(String name, int angle, double range, double eye) {}
    private static final List<Camera> VIEWS = List.of(new Camera("side", -91, 1.92, 1.02),
            new Camera("front", 56, 1.93, 1.49), new Camera("high", -125, 1.65, 2.62));
    // Sample the real renderer between two server steps, including entities in the frozen level.
    private record Exposure(float partial) implements DeltaTracker {
        @Override public float getGameTimeDeltaTicks() { return 1F / SAMPLES; }
        @Override public float getGameTimeDeltaPartialTick(boolean running) { return partial; }
        @Override public float getRealtimeDeltaTicks() { return 1F / SAMPLES; }
    }

    private static CarnivalScenario run;
    private int stage, waiting, take, frame, sample, quiet, failures;
    private CompletableFuture<?> pending;
    private boolean finished, reading, stepped;
    private final Set<String> seen = new HashSet<>();
    private final Set<Integer> directions = new HashSet<>();
    private final Set<Integer> levels = new HashSet<>();
    private final Set<Integer> notes = new HashSet<>();
    private Path output;

    // Only the server thread stages and measures bodies. Read its results after joining the future.
    private DigimonEntity bird, foe;
    private int birdId, foeId, hits, gauge;
    private float health, mine;
    private boolean hurt;
    private boolean exposed;
    private double thrown, previousTravel;
    private Vec3 before;

    private CarnivalScenario() {}

    public static void tick(Minecraft client) {
        if (!ENABLED || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        if (run == null) run = new CarnivalScenario();
        if (run.finished) return;
        try {
            run.advance(client);
        } catch (RuntimeException failure) {
            Constants.LOG.error("[client-scenario] FAIL carnival stage={} take={} frame={}", run.stage, run.take, run.frame, failure);
            run.finished = true;
            client.stop();
        }
    }

    private void advance(Minecraft client) {
        if (++waiting > 12000) throw new IllegalStateException("Timed out waiting for the next frame");
        if (pending != null) {
            if (!pending.isDone()) return;
            pending.join();
            pending = null;
        }
        MinecraftServer server = client.getSingleplayerServer();
        switch (stage) {
            case 0 -> {
                client.options.pauseOnLostFocus = false;
                if (client.gui.overlay() != null || client.gui.screen() == null || !client.isGameLoadFinished()) return;
                SceneFrame.pinOptions(client);
            }
            case 1 -> {
                if (client.gui.overlay() != null) return;
                try {
                    SceneWorld.create(client);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            case 2 -> {
                if (!SceneWorld.joined(client)) return;
                pending = server.submit(() -> SceneWorld.stage(server));
            }
            case 3 -> {
                if (client.gui.screen() != null) {
                    client.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
                    return;
                }
                if (client.player.tickCount < 60) return;
                if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
                output = client.gameDirectory.toPath().resolve(SAMPLES == 1 ? "digicube_carnival" : "digicube_carnival_60");
                pending = server.submit(() -> {
                    var player = server.getPlayerList().getPlayers().getFirst();
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.getAttribute(Attributes.SCALE).setBaseValue(.35);
                    SceneWorld.freeze(server);
                });
            }
            case 4 -> {
                frame = -3;
                seen.clear();
                directions.clear();
                levels.clear();
                notes.clear();
                pending = server.submit(() -> place(server.overworld(), TAKES.get(take)));
            }
            case 5 -> {
                if (!film(client, server, TAKES.get(take))) return;
                if (++take < TAKES.size()) {
                    stage = 4;
                    return;
                }
                Constants.LOG.info("[client-scenario] {} carnival takes={} failed={}", failures == 0 ? "PASS" : "FAIL", take, failures);
                finished = true;
                client.stop();
            }
            default -> throw new IllegalStateException("Unknown stage " + stage);
        }
        stage++;
        waiting = 0;
    }

    private static DigimonEntity actor(ServerLevel level, String species, Vec3 at, int facing) {
        var body = DigimonEntity.spawnWild(level, DigimonSpeciesRegistry.getOrThrow(Constants.id(species)), 20, at);
        body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        body.setHealth(body.getMaxHealth());
        body.setYRot(facing);
        body.yBodyRot = body.yHeadRot = facing;
        // Keep gravity and launch physics live, but take wandering out of the blocking.
        body.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        for (var attack : body.speciesAttacks()) body.setManual(attack, true);
        return body;
    }

    private void place(ServerLevel level, Take shot) {
        if (foe != null) foe.discard();
        // Keep the same bird for two successive sambas so the game's own alternation selects the other side.
        if (shot.name.equals("mirror")) {
            bird.snapTo(START.x, START.y, START.z, 0, 0);
            bird.yBodyRot = bird.yHeadRot = 0;
            bird.setDeltaMovement(Vec3.ZERO);
        } else {
            if (bird != null) bird.discard();
            bird = actor(level, "muchomon", START, 0);
        }
        if (shot.clip.isEmpty()) {
            var species = DigimonSpeciesRegistry.getOrThrow(Constants.id("muchomon"));
            bird.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(species.baseSpeed());
        }
        before = START.add(0, 0, shot.distance);
        foe = actor(level, "agumon", before, 180);
        birdId = bird.getId();
        foeId = foe.getId();
        bird.setGauge(bird.speciesAttacks().getFirst(), shot.beats);
        hits = 0;
        exposed = hurt = false;
        previousTravel = thrown = 0;
        health = foe.getHealth();
        mine = bird.getHealth();
    }

    private void step(MinecraftServer server, Take shot) {
        bird.setTarget(null);
        foe.setTarget(null);
        bird.setAggressive(true);
        if (shot.clip.isEmpty()) {
            // Use real facing steps and let the client choose its clips from the motion it receives.
            int t = frame - LEAD;
            bird.getNavigation().stop();
            bird.getLookControl().setLookAt(foe, 30, 30);
            var move = (DigimonMoveControl) bird.getMoveControl();
            if (t >= 0 && t < 13) move.walkFacing(0, -1, 0, .82);
            else if (t >= 23 && t < 33) move.walkFacing(0, 0, 1, .62);
            else if (t >= 43 && t < 55) move.walkFacing(0, 0, -1, .62);
            else move.walkFacing(0, 0, 0, 0);
        } else if (frame == LEAD) {
            if (shot.clip.startsWith("counter")) bird.startAttack(CounterAttacks.of(bird.speciesAttacks()).attack(), foe);
            else if (!bird.castCompound(bird.speciesAttacks().getFirst(), foe)) throw new IllegalStateException("Cast refused at " + bird.position() + " against " + foe.position());
        }
        if (frame == LEAD + 7 && shot.name.equals("answer")) {
            foe.startAttack(foe.speciesAttacks().stream().filter(a -> a.id().getPath().equals("claw")).findFirst().orElseThrow(), bird);
        }
        if (!server.tickRateManager().stepGameIfPaused(1)) throw new IllegalStateException("World is running");
    }

    private void measure(MinecraftServer server, Take shot) {
        if (server.tickRateManager().isSteppingForward()) return;
        if (foe.getHealth() < health - .01) {
            hits++;
            health = foe.getHealth();
        }
        gauge = Math.round(3 * bird.shownGauge());
        exposed |= ExposedMark.exposed(shot.name.equals("trip") ? bird : foe);
        previousTravel = thrown;
        thrown = Math.max(thrown, foe.position().subtract(before).horizontalDistance());
        hurt |= bird.getHealth() < mine;
        stepped = true;
    }

    private boolean film(Minecraft client, MinecraftServer server, Take shot) {
        if (!stepped) {
            if (!reading) pending = server.submit(() -> step(server, shot));
            else pending = server.submit(() -> measure(server, shot));
            reading = true;
            return false;
        }
        if (client.level.tickRateManager().isSteppingForward()) quiet = 0;
        if (++quiet < 3) return false;
        if (frame >= 0) {
            var dancer = (DigimonEntity) client.level.getEntity(birdId);
            var other = (DigimonEntity) client.level.getEntity(foeId);
            if (dancer == null || other == null) return false;
            if (sample < SAMPLES) {
                if (dancer.attackAnimationState.isStarted()) seen.add(dancer.getAttackAnimationName());
                levels.add(Math.round(3 * dancer.shownGauge()));
                if (shot.clip.isEmpty() && dancer.getSway(1) > .75F && dancer.getGroundAnimationAmount(1) > .7F) {
                    float[] shares = dancer.getGaitShares(1);
                    for (int i = 1; i < shares.length; i++) if (shares[i] > .8F) directions.add(i);
                }
                var images = new CompletableFuture<?>[VIEWS.size()];
                for (int view = 0; view < VIEWS.size(); view++) {
                    images[view] = capture(client, shot, VIEWS.get(view));
                }
                sample++;
                pending = CompletableFuture.allOf(images);
                return false;
            }
        }
        waiting = sample = quiet = 0;
        stepped = reading = false;
        if (++frame < LEAD + shot.duration) return false;
        boolean pass = hits == shot.hits && gauge == shot.left && levels.containsAll(List.of(shot.beats, shot.left))
                && (shot.clip.isEmpty() ? seen.isEmpty() && directions.containsAll(List.of(1, 2, 3))
                : seen.contains(shot.clip) && seen.size() == (shot.clip.startsWith("counter") ? 2 : 1))
                && notes.containsAll(levels) && (!shot.name.equals("samba") || levels.contains(2))
                && (!shot.clip.startsWith("counter") || seen.contains("counter_slap") && exposed)
                && (!shot.name.equals("answer") || thrown > 1 && !hurt)
                && (!shot.name.equals("drop") || thrown > .6);
        if (!pass) failures++;
        Constants.LOG.info("[client-carnival] {} {} frames={} clips={} hits={} beats={} notes={} left={} exposed={} travel={} directions={}",
                pass ? "PASS" : "FAIL", shot.name, frame * SAMPLES, seen, hits, levels, notes, gauge, exposed, thrown, directions);
        return true;
    }

    private CompletableFuture<Void> capture(Minecraft client, Take shot, Camera camera) {
        var time = new Exposure((sample + 1F) / SAMPLES);
        double tick = frame - 1 + time.partial;
        double travel = previousTravel + (thrown - previousTravel) * time.partial;
        double widening = Math.clamp((travel - .4) / 3, 0, 1);
        double jump = shot.name.equals("drop") ? Math.clamp((10 - Math.abs(tick - LEAD - 23)) / 6., 0, 1) : 0;
        double range = camera.range + .27 + .22 * jump + widening * 1.04 + (shot.name.equals("jab") ? .34 : 0);
        double angle = Math.toRadians(camera.angle);
        double center = shot.distance * .42 + widening * 1.27;
        if (shot.name.equals("jab")) center += Math.clamp((tick - LEAD - 1) / 8., 0, 1) * 1.12;
        double focus = START.x;
        if (shot.clip.isEmpty()) {
            // Hold the grass still so the steps can be read against the ground.
            center = 0;
            focus += .24;
            range += .52;
            if (camera.name.equals("front")) {
                angle = Math.toRadians(-33);
                center = -.92;
                range -= .1;
            }
        }
        if (shot.clip.startsWith("tropical_beak_samba")) {
            range += .34;
            focus += shot.name.equals("mirror") ? -.25 : .25;
        }
        if (shot.name.equals("answer") && camera.name.equals("front")) angle = Math.toRadians(-48);
        boolean portrait = shot.name.equals("trip") && camera.name.equals("front");
        if (portrait) {
            center = -.17;
            range = 1.89;
            angle = Math.toRadians(39);
        }
        boolean profile = shot.name.equals("trip") && camera.name.equals("side");
        if (profile) {
            range += .29;
            center -= .24;
        }
        double x = focus - Math.sin(angle) * range, z = START.z + center + Math.cos(angle) * range;
        double eye = portrait ? 1.19 : camera.eye + widening * .25 + .13;
        var player = client.player;
        float yaw = (float) Math.toDegrees(Math.atan2(x - focus, START.z + center - z));
        float pitch = (float) Math.toDegrees(Math.atan2(eye - (portrait || profile ? .71 : .96) - .12 * jump, range));
        player.snapTo(x, START.y + eye - player.getEyeHeight(), z, yaw, pitch);
        player.setYHeadRot(yaw);
        player.setOldPosAndRot();
        player.setDeltaMovement(Vec3.ZERO);
        Path file = output.resolve(shot.name).resolve(camera.name).resolve(String.format(Locale.ROOT, "%03d.png", frame * SAMPLES + sample));
        var saved = new CompletableFuture<Void>();
        SceneFrame.capture(client, SceneFrame.POINTER_X, SceneFrame.POINTER_Y, false, time, image -> {
            try (image) {
                if (camera == VIEWS.getFirst()) notes.add(countNotes(image));
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
                saved.complete(null);
            } catch (IOException | RuntimeException failure) {
                saved.completeExceptionally(failure);
            }
        });
        return saved;
    }

    /** The three distinct dark outlines in the side view, allowing for lighting and rounding at readback. */
    private static int countNotes(NativeImage image) {
        int[] pixels = image.getPixels();
        int found = 0;
        for (int ink : new int[]{0x321c2e, 0x182238, 0x331632}) {
            int area = 0;
            for (int i = 0; i < pixels.length * 5 / 12; i++) {
                int pixel = pixels[i];
                if (Math.abs(ARGB.red(pixel) - ARGB.red(ink)) < 5 && Math.abs(ARGB.green(pixel) - ARGB.green(ink)) < 5
                        && Math.abs(ARGB.blue(pixel) - ARGB.blue(ink)) < 5 && ++area >= 50) {
                    found++;
                    break;
                }
            }
        }
        return found;
    }
}
