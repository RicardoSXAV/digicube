package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.party.RiderControls;
import com.digicube.digivice.Digivices;
import com.digicube.party.PartyManager;
import com.digicube.party.PartySavedData;
import com.digicube.platform.Services;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * {@code DIGICUBE_CLIENT_SCENARIO=flight_film} (development only, inert otherwise): a body that never lands
 * ({@code locomotion.flight.aloft}; {@code DIGICUBE_FILM_SPECIES}, Airdramon without it) filmed by the game itself as it
 * plays, with its window hidden. In the scenes world ({@link SceneWorld}) it flies each {@link Shot} once for every one of
 * the shot's cameras, a frame a client tick, kept in {@code digicube_film/<shot>/<camera>/<frame>.png}: alone (holding
 * still, setting off, cruising and arriving, turning about, over a wall), with its tamer (coming down to them, following
 * them as they walk), and under the tamer as its rider, whose keys the scenario presses (turns, a coast and a flare, a
 * climb and a dive, a boost, barrel rolls, the low hover and getting off). {@code DIGICUBE_FILM_SHOTS} names the shots to
 * film (a regular expression) when not all.
 *
 * <p>The pictures are for eyes; what it checks is that each shot was whole: the body was there on every frame and, where
 * the shot is ridden, its rider was on it at the first one. Each logs {@code [client-film] PASS|FAIL <shot> <camera> ...};
 * the run ends with {@code [client-scenario] PASS|FAIL flight_film} and quits.
 */
public final class FlightFilm {

    private static final String NAME = System.getenv("DIGICUBE_CLIENT_SCENARIO");
    private static final String SPECIES = System.getenv().getOrDefault("DIGICUBE_FILM_SPECIES", "airdramon");
    private static final String ONLY = System.getenv("DIGICUBE_FILM_SHOTS");
    private static final int LOAD_LIMIT = 12_000, WAIT_LIMIT = 1_200;
    /** The tamer's age by which the first join's screens have opened; the Partner Link waits 20 ticks. */
    private static final int FIRST_JOIN_TICKS = 60;
    /** Ticks a shot runs before its first frame: the body settles where it was put, a rider gets on. */
    private static final int LEAD = 24;
    /** {@code DIGICUBE_FILM_TRACE}: the body's place and speed logged every ten ticks of a shot. */
    private static final boolean TRACE = System.getenv("DIGICUBE_FILM_TRACE") != null;
    private static final double X = SceneWorld.X, G = SceneWorld.Y, Z = SceneWorld.Z;

    /**
     * Where the film's camera stands this frame, for the camera's own mixin: x, y, z, yaw, pitch; null for the game's own
     * camera.
     */
    public static volatile double[] camera;

    private enum Who { WILD, PARTNER, RIDDEN }

    private enum Kind { TRACK, FIXED, CHASE, OWN }

    /**
     * A camera. {@code TRACK}: {@code a} degrees round the body from the scene's +z, {@code b} blocks off, {@code c} blocks
     * over it, moving with it. {@code FIXED}: at {@code a, b, c} from the scene's middle (b over the ground), turning to
     * it. {@code CHASE}: {@code b} blocks behind its heading, {@code c} over. {@code OWN}: the game's own camera on the
     * tamer, third person ({@code a} 1) or first. Each aims {@code back} blocks behind the body's head and {@code up} over.
     */
    private record Cam(String name, Kind kind, double a, double b, double c, double back, double up) {}

    private static Cam track(String name, double angle, double off, double over) { return new Cam(name, Kind.TRACK, angle, off, over, 3.2, .2); }
    private static Cam fixed(String name, double x, double over, double z) { return new Cam(name, Kind.FIXED, x, over, z, 3.2, .2); }
    private static Cam chase(String name, double off, double over) { return new Cam(name, Kind.CHASE, 0, off, over, 0, .8); }
    private static Cam own(String name, boolean third) { return new Cam(name, Kind.OWN, third ? 1 : 0, 0, 0, 0, 0); }

    /** The server's side of a shot: its level, the tamer and the body. */
    private static final class Scene {
        MinecraftServer server;
        ServerLevel level;
        ServerPlayer tamer;
        DigimonEntity body;
        double cruise;

        void place(double x, double over, double z, float yaw) {
            body.getNavigation().stop();
            body.snapTo(x, G + over, z, yaw, 0);
            body.setDeltaMovement(Vec3.ZERO);
            body.yBodyRot = body.yHeadRot = yaw;
        }

        /** A goal's path reaches only so far: the place is asked for again, as a goal does, until the body is there. */
        void fly(double x, double z) {
            double dx = body.getX() - x, dz = body.getZ() - z;
            if (body.getNavigation().isDone() && dx * dx + dz * dz > 1.5) body.getNavigation().moveTo(x, G, z, body.modifierForPace(cruise));
        }

        void tamerAt(double x, double z, float yaw) { tamer.teleportTo(level, x, G, z, java.util.Set.of(), yaw, 0, true); }
    }

    /**
     * A shot: who the body is, the frames it lasts, what the server does at tick {@code t} (from -{@link #LEAD}; null for
     * nothing) and what the tamer's client does (keys and view; null for nothing), and its cameras.
     */
    private record Shot(String name, Who who, int ticks, BiConsumer<Scene, Integer> server, BiConsumer<Minecraft, Integer> client, List<Cam> cams) {}

    private static final List<Shot> SHOTS = List.of(
            new Shot("hover", Who.WILD, 96, (s, t) -> { if (t == -LEAD) s.place(X, 3.2, Z, 0); s.body.getNavigation().stop(); }, null,
                    List.of(new Cam("side", Kind.TRACK, 90, 11, -.2, 2.2, -.9), new Cam("front", Kind.TRACK, 0, 10, 0, 1., -.9), new Cam("quarter", Kind.TRACK, 40, 11, 2.5, 2., -.9),
                            new Cam("rear", Kind.TRACK, 150, 11, 2.5, 2., -.9))),
            new Shot("cruise", Who.WILD, 170, (s, t) -> { if (t == -LEAD) s.place(X, 3.2, Z - 32, 0); if (t < 0) s.body.getNavigation().stop(); else s.fly(X, Z + 32); }, null,
                    List.of(track("side", 90, 14, .5), track("rear_quarter", 150, 12, 4), fixed("ground", 13, 1.7, 0))),
            new Shot("turn_about", Who.WILD, 130, (s, t) -> {
                if (t == -LEAD) s.place(X, 3.2, Z + 14, 180);
                if (t < -1) s.body.getNavigation().stop();
                if (t == -1) s.body.setDeltaMovement(0, 0, -s.cruise);
                if (t >= 0) s.fly(X, Z + 46);
            }, null, List.of(new Cam("above", Kind.TRACK, 180, .5, 19, 2, 0), fixed("quarter", 15, 8, 12), track("side", 90, 15, 1))),
            new Shot("over_wall", Who.WILD, 200, (s, t) -> {
                if (t == -LEAD) { wall(s.level, true); s.place(X, 3.2, Z - 30, 0); }
                if (t < 0) s.body.getNavigation().stop(); else s.fly(X, Z + 30);
            }, null, List.of(track("side", 90, 16, 2), fixed("far", 20, 6, -6))),
            new Shot("to_tamer", Who.PARTNER, 190, (s, t) -> { if (t == -LEAD) { s.tamerAt(X, Z, 180); s.place(X, 3.2, Z - 30, 0); } }, (m, t) -> lookAtBody(m),
                    List.of(fixed("side", 13, 2.4, -7), own("tamer", false), fixed("high", 9, 7, 6))),
            new Shot("tamer_walks", Who.PARTNER, 200, (s, t) -> { if (t == -LEAD) { s.tamerAt(X, Z - 20, 0); s.place(X + 3, 1.3, Z - 23, 0); } }, (m, t) -> {
                m.player.setYRot(0);
                m.player.setXRot(0);
                m.options.keyUp.setDown(t >= 10 && t < 140);
            }, List.of(track("side", 90, 14, 1.2), track("front_quarter", 35, 13, 3))),
            new Shot("ride_turns", Who.RIDDEN, 230, (s, t) -> { if (t == -LEAD) { s.place(X, 1.3, Z - 34, 0); s.tamerAt(X + 2, Z - 34, 0); } if (t == -LEAD + 8) s.body.giveRide(s.tamer); },
                    (m, t) -> keys(m, t >= 0, 0, false, false, false, (float) (t < 50 ? 0 : t < 85 ? -(t - 50) * 2.6 : t < 120 ? -91 : t < 170 ? -91 + (t - 120) * 3.2 : 69), t < 30 ? -14 : 0),
                    List.of(chase("chase", 13, 4.5), track("side", 90, 16, 2), new Cam("above", Kind.TRACK, 180, .5, 22, 2, 0), own("rider", true))),
            new Shot("ride_coast_flare", Who.RIDDEN, 210, (s, t) -> { if (t == -LEAD) { s.place(X, 5, Z - 36, 0); s.tamerAt(X + 2, Z - 36, 0); } if (t == -LEAD + 8) s.body.giveRide(s.tamer); },
                    (m, t) -> keys(m, t >= 0 && t < 50, t >= 125 && t < 150 ? -1 : 0, false, false, false, 0, 0),
                    List.of(track("side", 90, 15, 1), chase("chase", 13, 4.5), own("rider", true))),
            new Shot("ride_climb_dive", Who.RIDDEN, 230, (s, t) -> { if (t == -LEAD) { s.place(X, 6, Z - 40, 0); s.tamerAt(X + 2, Z - 40, 0); } if (t == -LEAD + 8) s.body.giveRide(s.tamer); },
                    (m, t) -> { keys(m, t >= 0, 0, t >= 40 && t < 80, false, false, 0, 0); RiderControls.scenarioDive(t >= 110 && t < 150); },
                    List.of(track("side", 90, 22, 0), chase("chase", 13, 4.5), own("rider", true))),
            new Shot("ride_boost", Who.RIDDEN, 150, (s, t) -> { if (t == -LEAD) { s.place(X, 5, Z - 40, 0); s.tamerAt(X + 2, Z - 40, 0); } if (t == -LEAD + 8) s.body.giveRide(s.tamer); },
                    (m, t) -> keys(m, t >= 0, 0, false, t >= 35 && t < 110, false, 0, 0), List.of(track("side", 90, 15, 1), chase("chase", 13, 4.5))),
            new Shot("ride_roll", Who.RIDDEN, 170, (s, t) -> { if (t == -LEAD) { s.place(X, 6, Z - 40, 0); s.tamerAt(X + 2, Z - 40, 0); } if (t == -LEAD + 8) s.body.giveRide(s.tamer); },
                    (m, t) -> {
                        // a double tap of the jump key with a side key held throws a barrel roll that way
                        boolean tap = t == 45 || t == 48 || t == 110 || t == 113;
                        keys(m, t >= 0, 0, tap, false, false, 0, 0);
                        m.options.keyLeft.setDown(t >= 43 && t < 52);
                        m.options.keyRight.setDown(t >= 108 && t < 117);
                    }, List.of(chase("chase", 12, 3.5), track("front", 0, 13, 2), track("side", 90, 15, 1))),
            new Shot("ride_low_off", Who.RIDDEN, 200, (s, t) -> {
                if (t == -LEAD) { s.place(X, 7, Z, 0); s.tamerAt(X + 2, Z, 0); }
                if (t == -LEAD + 8) s.body.giveRide(s.tamer);
                if (t == 120) s.tamer.stopRiding();
            }, (m, t) -> { keys(m, false, 0, false, false, false, 0, 0); RiderControls.scenarioDive(t >= 15 && t < 80); },
                    List.of(new Cam("side", Kind.TRACK, 90, 12, .5, 2.5, -.3), new Cam("quarter", Kind.TRACK, 40, 11, 2.5, 2.5, -.3))));

    private static FlightFilm run;

    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> failures = new ArrayList<>();
    private final Scene scene = new Scene();
    private Step step;
    private int ticks, checks;
    private boolean over;
    private Path folder;
    private volatile int id = -1;
    private Who made;
    /** The shot being filmed: its tick, frames asked for and still being read back, frames with no body, the rider seen. */
    private int at = Integer.MIN_VALUE, pending, missing;
    private boolean seated;
    private float chaseYaw;

    private record Step(String what, int limit, Action action) {}

    @FunctionalInterface
    private interface Action {
        boolean run(Minecraft minecraft) throws IOException;
    }

    private FlightFilm() {
        add("waiting for the title screen", LOAD_LIMIT, minecraft -> {
            minecraft.options.pauseOnLostFocus = false;
            return minecraft.gui.overlay() == null && minecraft.gui.screen() != null && minecraft.isGameLoadFinished();
        });
        add("pinning the options", WAIT_LIMIT, minecraft -> {
            SceneFrame.pinOptions(minecraft);
            return true;
        });
        add("waiting for a reload", LOAD_LIMIT, minecraft -> minecraft.gui.overlay() == null);
        add("creating the scenes world", WAIT_LIMIT, minecraft -> {
            SceneWorld.create(minecraft);
            return true;
        });
        add("joining the scenes world", LOAD_LIMIT, SceneWorld::joined);
        add("staging the server", WAIT_LIMIT, onServer(SceneWorld::stage));
        add("closing the first join's screens", WAIT_LIMIT, FlightFilm::closeFirstJoin);
        add("preparing the tamer", WAIT_LIMIT, onServer(this::prepare));
        add("hiding the HUD", WAIT_LIMIT, minecraft -> {
            if (!minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
            folder = minecraft.gameDirectory.toPath().resolve("digicube_film");
            if (ONLY == null) clear(folder);
            return true;
        });
        for (Shot shot : SHOTS) {
            if (ONLY != null && !shot.name().matches(ONLY)) continue;
            for (Cam cam : shot.cams()) {
                add("casting " + shot.name(), WAIT_LIMIT, onServer(server -> cast(shot.who())));
                add("filming " + shot.name() + " from " + cam.name(), shot.ticks() + LEAD + WAIT_LIMIT, minecraft -> film(minecraft, shot, cam));
            }
        }
    }

    public static void tick(Minecraft minecraft) {
        if (!"flight_film".equals(NAME) || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        if (run == null) run = new FlightFilm();
        run.advance(minecraft);
    }

    private void advance(Minecraft minecraft) {
        if (over) return;
        try {
            while (true) {
                if (step == null) {
                    step = steps.poll();
                    ticks = 0;
                    if (step == null) {
                        finish(minecraft);
                        return;
                    }
                }
                if (!step.action().run(minecraft)) {
                    if (++ticks > step.limit()) {
                        failures.add(step.what() + " took over " + step.limit() + " ticks");
                        Constants.LOG.error("[client-film] FAIL {} took over {} ticks", step.what(), step.limit());
                        finish(minecraft);
                    }
                    return;
                }
                step = null;
            }
        } catch (IOException | RuntimeException failure) {
            Constants.LOG.error("[client-scenario] flight_film failed while {}", step.what(), failure);
            failures.add(step.what() + ": " + failure);
            finish(minecraft);
        }
    }

    /** Server thread: the tamer in creative with its Digivice (partners come out of it). */
    private void prepare(MinecraftServer server) {
        scene.server = server;
        scene.level = server.overworld();
        scene.tamer = server.getPlayerList().getPlayers().getFirst();
        scene.tamer.setGameMode(GameType.CREATIVE);
        Digivices.replace(scene.tamer, new ItemStack(DCItems.DIGIVICE));
        var flight = DigimonSpeciesRegistry.getOrThrow(Constants.id(SPECIES)).locomotion().flight();
        if (flight == null || flight.aloft() == null) throw new IllegalStateException(SPECIES + " is not a body that never lands");
        scene.cruise = flight.speed();
    }

    /** Server thread: the body a shot needs, a wild one or the tamer's partner, made once and kept while shots share it. */
    private void cast(Who who) {
        wall(scene.level, false);
        if (scene.tamer.isPassenger()) scene.tamer.stopRiding();
        boolean partner = who != Who.WILD;
        if (scene.body != null && scene.body.isAlive() && (made != Who.WILD) == partner) return;
        if (scene.body != null) {
            if (made != Who.WILD) throw new IllegalStateException("the wild shots come before the partner's");
            scene.body.discard();
        }
        var species = DigimonSpeciesRegistry.getOrThrow(Constants.id(SPECIES));
        if (partner) {
            DigimonEntity born = DCEntityTypes.DIGIMON.create(scene.level, EntitySpawnReason.COMMAND);
            if (born == null) throw new IllegalStateException("no Digimon");
            born.initializeAs(species, 20);
            born.setPos(X + 3, G + 2, Z + 3);
            scene.body = PartyManager.live(PartySavedData.get(scene.server), PartyManager.give(scene.tamer, born));
            if (scene.body == null) throw new IllegalStateException("the partner stayed in the Digivice");
        } else {
            scene.tamerAt(X + 44, Z, 90);
            scene.body = DigimonEntity.spawnWild(scene.level, species, 20, new Vec3(X, G + 3, Z));
        }
        scene.body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10_000);
        scene.body.setHealth(scene.body.getMaxHealth());
        made = who;
        id = scene.body.getId();
    }

    /** A wall across the scene six blocks high, or none. */
    private static void wall(ServerLevel level, boolean up) {
        for (int x = -8; x <= 8; x++) for (int y = 0; y < 6; y++)
            level.setBlock(BlockPos.containing(X + x, G + y, Z), up ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
    }

    /** One client tick of a shot: both sides play it, and from its first frame on the camera is set and the frame taken. */
    private boolean film(Minecraft minecraft, Shot shot, Cam cam) {
        if (at == Integer.MIN_VALUE) {
            at = -LEAD;
            missing = 0;
            seated = false;
            minecraft.options.setCameraType(cam.kind() == Kind.OWN && cam.a() == 0 ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        }
        if (at >= shot.ticks()) {
            camera = null;
            release(minecraft);
            if (pending > 0) return false;
            boolean whole = missing == 0 && (shot.who() != Who.RIDDEN || seated);
            checks++;
            String said = String.format(Locale.ROOT, "%s %s: %d frames, the body missing on %d%s", shot.name(), cam.name(), shot.ticks(), missing,
                    shot.who() == Who.RIDDEN ? seated ? ", its rider on it" : ", no rider on it" : "");
            if (!whole) failures.add(said);
            Constants.LOG.info("[client-film] {} {}", whole ? "PASS" : "FAIL", said);
            at = Integer.MIN_VALUE;
            return true;
        }
        int t = at++;
        if (shot.server() != null) scene.server.execute(() -> shot.server().accept(scene, t));
        if (shot.client() != null) shot.client().accept(minecraft, t);
        if (t < 0) return false;
        if (!(minecraft.level.getEntity(id) instanceof DigimonEntity him)) {
            missing++;
            return false;
        }
        if (t == 0) {
            seated = minecraft.player.getVehicle() == him;
            chaseYaw = him.getYRot();
        }
        aim(him, cam);
        if (TRACE && t % 10 == 0) Constants.LOG.info(String.format(Locale.ROOT, "[client-film] TRACE %s t=%d at=(%.1f %.1f %.1f) v=(%.2f %.2f %.2f) dives=%s",
                shot.name(), t, him.getX(), him.getY(), him.getZ(), him.getDeltaMovement().x, him.getDeltaMovement().y, him.getDeltaMovement().z, DigimonEntity.localRiderDives));
        pending++;
        Path file = folder.resolve(shot.name()).resolve(cam.name()).resolve(String.format(Locale.ROOT, "%03d.png", t));
        SceneFrame.capture(minecraft, SceneFrame.POINTER_X, SceneFrame.POINTER_Y, false, image -> taken(image, file));
        return false;
    }

    /** Stands the film's camera for this frame. */
    private void aim(DigimonEntity him, Cam cam) {
        if (cam.kind() == Kind.OWN) {
            camera = null;
            return;
        }
        double heading = Math.toRadians(him.getYRot());
        double tx = him.getX() + Math.sin(heading) * cam.back(), ty = him.getY() + 1 + cam.up(), tz = him.getZ() - Math.cos(heading) * cam.back();
        double x, y, z;
        switch (cam.kind()) {
            case TRACK -> {
                double a = Math.toRadians(cam.a());
                x = tx + Math.sin(a) * cam.b();
                y = ty + cam.c();
                z = tz + Math.cos(a) * cam.b();
            }
            case FIXED -> {
                x = X + cam.a();
                y = G + cam.b();
                z = Z + cam.c();
            }
            default -> {
                chaseYaw += net.minecraft.util.Mth.wrapDegrees(him.getYRot() - chaseYaw) * .12F;
                double back = Math.toRadians(chaseYaw);
                x = him.getX() + Math.sin(back) * cam.b();
                y = him.getY() + cam.c();
                z = him.getZ() - Math.cos(back) * cam.b();
            }
        }
        double lx = tx - x, ly = ty - y, lz = tz - z;
        camera = new double[]{x, y, z, Math.toDegrees(Math.atan2(-lx, lz)), -Math.toDegrees(Math.atan2(ly, Math.sqrt(lx * lx + lz * lz)))};
    }

    private void taken(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        } finally {
            pending--;
        }
    }

    /** The tamer's keys and view for a tick: forward, back (-1) or neither, jump, sprint, and where they look. */
    private static void keys(Minecraft minecraft, boolean forward, int back, boolean jump, boolean sprint, boolean dive, float yaw, float pitch) {
        var options = minecraft.options;
        options.keyUp.setDown(forward);
        options.keyDown.setDown(back < 0);
        options.keyJump.setDown(jump);
        options.keySprint.setDown(sprint);
        RiderControls.scenarioDive(dive);
        minecraft.player.setYRot(yaw);
        minecraft.player.setXRot(pitch);
    }

    private static void release(Minecraft minecraft) {
        var options = minecraft.options;
        for (var key : List.of(options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump, options.keySprint)) key.setDown(false);
        RiderControls.scenarioDive(false);
    }

    /** The tamer turns to the body, wherever it is. */
    private static void lookAtBody(Minecraft minecraft) {
        if (run == null || !(minecraft.level.getEntity(run.id) instanceof DigimonEntity him)) return;
        var player = minecraft.player;
        double lx = him.getX() - player.getX(), ly = him.getY() + .6 - player.getEyeY(), lz = him.getZ() - player.getZ();
        player.setYRot((float) Math.toDegrees(Math.atan2(-lx, lz)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(ly, Math.sqrt(lx * lx + lz * lz))));
    }

    private void finish(Minecraft minecraft) {
        over = true;
        camera = null;
        Constants.LOG.info("[client-scenario] {} flight_film checks={} failed={}", failures.isEmpty() ? "PASS" : "FAIL", checks, failures.size());
        minecraft.stop();
    }

    private void add(String what, int limit, Action action) {
        steps.add(new Step(what, limit, action));
    }

    private static void clear(Path folder) throws IOException {
        if (Files.exists(folder)) {
            try (Stream<Path> walk = Files.walk(folder)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        Files.createDirectories(folder);
    }

    private static boolean closeFirstJoin(Minecraft minecraft) {
        Screen screen = minecraft.gui.screen();
        if (screen != null) {
            screen.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
            return false;
        }
        return minecraft.player != null && minecraft.player.tickCount >= FIRST_JOIN_TICKS;
    }

    private static Action onServer(Consumer<MinecraftServer> work) {
        CompletableFuture<?>[] done = {null};
        return minecraft -> {
            if (done[0] == null) {
                MinecraftServer server = minecraft.getSingleplayerServer();
                if (server == null) throw new IllegalStateException("no integrated server");
                done[0] = server.submit(() -> work.accept(server));
            }
            if (!done[0].isDone()) return false;
            done[0].join();
            return true;
        };
    }
}
