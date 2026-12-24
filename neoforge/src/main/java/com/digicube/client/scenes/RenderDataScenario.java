package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digivice.Digivices;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.render.BurnedVisuals;
import com.digicube.fabric.client.render.CombatMarkBadges;
import com.digicube.fabric.client.render.DigimonRenderer;
import com.digicube.fabric.client.render.InkedVisuals;
import com.digicube.fabric.client.render.RiderVisuals;
import com.digicube.fabric.client.render.ShockCrackle;
import com.digicube.fabric.client.render.ShockedBodies;
import com.digicube.party.PartySavedData;
import com.digicube.platform.ClientServices;
import com.digicube.platform.Services;
import com.digicube.platform.services.RenderDataKey;
import com.digicube.registry.DCEffects;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * {@code DIGICUBE_CLIENT_SCENARIO=render_data} on NeoForge (development only, inert otherwise): the data DigiCube puts
 * on render states ({@link RenderDataKey}) is still on them when they are drawn. NeoForge clears its own render data
 * after an entity's extraction, so a key kept there would be gone, with nothing logged: no emblem, no ink, no flames.
 *
 * <p>In the scenes world ({@link SceneWorld}) it stages a cow Burned, Inked and shocked, an unmarked cow beside it, and
 * the tamer riding a Greymon seen from behind. Each time one of them is drawn ({@link RenderLivingEvent.Post}) its state
 * must carry exactly what its own body shows now, key by key, so nothing is lost on the way and nothing comes from
 * another body or an earlier frame, and must still carry it once the frame is drawn (the models are posed after the
 * submits); the marked cow's must be empty again once its marks end. No other body may be drawn in the level. A state
 * given to a second body must keep nothing of the first. A level state's data must last from its extraction to its
 * submits and be gone at the next extraction, and its emblem rows must be those of the marked bodies drawn. Each case
 * logs {@code [client-render-data] PASS|FAIL <case> ...}; the run ends with
 * {@code [client-scenario] PASS|FAIL render_data cases=<n> failed=<n>} and quits. The frames to look at are saved in
 * {@code render_data/} of the run's folder.
 */
public final class RenderDataScenario {

    private static final String NAME = System.getenv("DIGICUBE_CLIENT_SCENARIO");
    /** Tick limits: the game's start and the world's creation, and every other wait. */
    private static final int LOAD_LIMIT = 12_000;
    private static final int WAIT_LIMIT = 600;
    /** The tamer's age by which the first join's screens have opened; the Partner Link waits 20 ticks. */
    private static final int FIRST_JOIN_TICKS = 60;
    /** Ticks a new body gets to reach the client, the marks last, the cow is watched after them, and the ride lasts. */
    private static final int ARRIVE_TICKS = 20, MARK_TICKS = 80, CLEAR_TICKS = 20, RIDE_TICKS = 40;
    /** Ticks a mark's flames, or a moved camera, get before the frame is saved, and the blocks the last one is seen from. */
    private static final int SETTLE_TICKS = 10, SIDE = 5;
    /** Where the cows stand, in view past the mount. */
    private static final double MARKED_X = 5.5, CONTROL_X = -4.5, COW_Z = 10.5;
    /** Mismatches a body's verdict names. */
    private static final int NAMED = 3;
    /** Where the rider's own choice of camera is kept. Moving the camera from the saddle changes it, for every later run too. */
    private static final Path CLIENT_SETTINGS = Services.PLATFORM.configDirectory().resolve("digicube-client.properties");

    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> failures = new ArrayList<>();
    private Step step;
    private int ticks, cases;
    private boolean over;
    /** The client settings as the run found them, or null for none; put back at its end. */
    private byte[] settingsBefore;
    private final Body marked = new Body("marked_cow"), control = new Body("control_cow"), mount = new Body("mount"), rider = new Body("rider");
    /** The level state's own slot: the number of the frame that filled it. */
    private final RenderDataKey<Integer> frameKey = ClientServices.PLATFORM.renderDataKey();
    private int frame, levelKept, levelLost, levelStale, rowsKept, rowsWrong, strays;
    /** Between a level state's extraction and its submits: the bodies drawn meanwhile are the level's, not a screen's. */
    private boolean inLevel;
    /** This frame's drawn states, and the marks they carried, in the order drawn. */
    private final List<Drawn> drawn = new ArrayList<>();
    private final List<Object> drawnMarks = new ArrayList<>();

    /** A state drawn this frame, its body and all it carried then. */
    private record Drawn(Body body, EntityRenderState state, List<Object> carried) {}

    private record Step(String what, int limit, Action action) {}

    @FunctionalInterface
    private interface Action {
        boolean run(Minecraft minecraft) throws IOException;
    }

    /** One body, and what its drawn states carried. */
    private static final class Body {
        private final String name;
        /** Set on the server's thread, before the body is added. */
        private volatile int id = -1;
        /** Frames, by what they carried; {@code cleared} are the clean ones after a marked one. */
        private int frames, wrong, marks, ink, burn, shock, pose, yaw, lean, clean, cleared;
        private final List<String> named = new ArrayList<>();

        private Body(String name) {
            this.name = name;
        }

        private void expect(String key, Object carried, Object shown) {
            if (Objects.equals(carried, shown)) return;
            wrong++;
            if (named.size() < NAMED) named.add(key + " carried " + carried + ", shown " + shown);
        }

        private String counts() {
            return frames + " frames, marks " + marks + ", ink " + ink + ", burn " + burn + ", shock " + shock + ", pose "
                    + pose + ", yaw " + yaw + ", lean " + lean + ", clean " + clean + ", cleared " + cleared
                    + ", wrong " + wrong + (named.isEmpty() ? "" : ": " + String.join(" | ", named));
        }
    }

    /** Called from the client's mod constructor: hooks the scenario up when this run asks for it. */
    public static void init() {
        if ("render_data".equals(NAME) && Services.PLATFORM.isDevelopmentEnvironment()) new RenderDataScenario().listen();
    }

    private void listen() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> advance(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(RenderLivingEvent.Post.class, event -> drawn(event.getRenderState()));
        NeoForge.EVENT_BUS.addListener(ExtractLevelRenderStateEvent.class, event -> levelExtracted(event.getRenderState()));
        NeoForge.EVENT_BUS.addListener(SubmitCustomGeometryEvent.class, event -> levelSubmitted(event.getLevelRenderState()));
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> frameDrawn());
    }

    private RenderDataScenario() {
        add("remembering the client settings", WAIT_LIMIT, minecraft -> {
            settingsBefore = Files.exists(CLIENT_SETTINGS) ? Files.readAllBytes(CLIENT_SETTINGS) : null;
            return true;
        });
        add("waiting for the title screen", LOAD_LIMIT, minecraft -> {
            minecraft.options.pauseOnLostFocus = false;
            return minecraft.gui.overlay() == null && minecraft.gui.screen() != null && minecraft.isGameLoadFinished();
        });
        add("creating the scenes world", WAIT_LIMIT, minecraft -> {
            SceneWorld.create(minecraft);
            return true;
        });
        add("joining the scenes world", LOAD_LIMIT, SceneWorld::joined);
        add("staging the server", WAIT_LIMIT, onServer(SceneWorld::stage));
        add("closing the first join's screens", WAIT_LIMIT, RenderDataScenario::closeFirstJoin);
        add("placing the cows", WAIT_LIMIT, onServer(server -> {
            cow(server.overworld(), marked, MARKED_X);
            cow(server.overworld(), control, CONTROL_X);
        }));
        add("letting the cows reach the client", WAIT_LIMIT, wait(ARRIVE_TICKS));
        add("marking a cow", WAIT_LIMIT, onServer(server -> {
            LivingEntity cow = (LivingEntity) server.overworld().getEntity(marked.id);
            cow.addEffect(new MobEffectInstance(DCEffects.INKED, MARK_TICKS));
            DigimonEntity.scorch(cow, MARK_TICKS);
        }));
        add("seeing the marks", WAIT_LIMIT, minecraft -> marked.marks > 0 && marked.ink > 0 && marked.burn > 0);
        add("letting the flames grow", WAIT_LIMIT, wait(SETTLE_TICKS));
        add("saving the marked cow", WAIT_LIMIT, picture("marked_cow"));
        add("shocking the cow", WAIT_LIMIT, minecraft -> {
            shock(minecraft, marked.id);
            return true;
        });
        add("seeing the shock", ShockCrackle.TICKS, minecraft -> marked.shock > 0);
        add("saving the shocked cow", WAIT_LIMIT, picture("shocked_cow"));
        add("giving a state to a second body", WAIT_LIMIT, minecraft -> {
            verdict(reused(minecraft));
            return true;
        });
        add("watching the marks end", MARK_TICKS + WAIT_LIMIT, minecraft -> marked.cleared > 0);
        add("watching the cow after them", WAIT_LIMIT, wait(CLEAR_TICKS));
        add("saving the cow after its marks", WAIT_LIMIT, picture("cow_after"));
        add("the cows' verdicts", WAIT_LIMIT, minecraft -> {
            verdict(marked, marked.marks > 0 && marked.ink > 0 && marked.burn > 0 && marked.shock > 0 && marked.cleared > 0
                    && marked.pose + marked.yaw + marked.lean == 0);
            verdict(control, control.clean > 0 && control.clean == control.frames);
            return true;
        });
        add("riding a Greymon", WAIT_LIMIT, onServer(this::ride));
        add("turning the camera on the tamer", WAIT_LIMIT, minecraft -> {
            if (!(minecraft.player.getVehicle() instanceof DigimonEntity)) return false;
            rider.id = minecraft.player.getId();
            minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            return true;
        });
        add("watching the ride", WAIT_LIMIT, wait(RIDE_TICKS));
        add("saving the rider from behind", WAIT_LIMIT, picture("rider_back"));
        add("the ride's verdicts", WAIT_LIMIT, minecraft -> {
            verdict(rider, rider.frames > 0 && rider.pose == rider.frames && rider.lean == rider.frames);
            verdict(mount, mount.clean >= rider.frames && mount.clean == mount.frames);
            boolean kept = levelKept > 0 && levelLost + levelStale == 0 && rowsKept > 0 && rowsWrong + strays == 0;
            verdict((kept ? "PASS" : "FAIL") + " level: kept to the submits in " + levelKept + " frames, lost in " + levelLost
                    + ", left from an earlier frame in " + levelStale + "; emblem rows those of the bodies drawn in " + rowsKept
                    + " frames, not in " + rowsWrong + "; other bodies drawn " + strays);
            return true;
        });
        add("looking from the side", WAIT_LIMIT, minecraft -> {
            Entity eye = EntityTypes.INTERACTION.create(minecraft.level, EntitySpawnReason.COMMAND);
            if (eye == null) throw new IllegalStateException("nothing to look from");
            eye.snapTo(minecraft.player.getX() + SIDE, minecraft.player.getY(), minecraft.player.getZ(), 90, 0);
            minecraft.options.setCameraType(CameraType.FIRST_PERSON);
            minecraft.setCameraEntity(eye);
            return true;
        });
        add("letting the camera settle", WAIT_LIMIT, wait(SETTLE_TICKS));
        add("saving the rider from the side", WAIT_LIMIT, picture("rider_side"));
    }

    private void levelExtracted(LevelRenderState state) {
        if (frameKey.get(state) != null) levelStale++;
        frameKey.set(state, ++frame);
        drawnMarks.clear();
        inLevel = true;
    }

    private void levelSubmitted(LevelRenderState state) {
        if (Objects.equals(frameKey.get(state), frame)) levelKept++;
        else levelLost++;
        inLevel = false;
        if (over) return;
        if (!rows(state).equals(drawnMarks)) rowsWrong++;
        else if (!drawnMarks.isEmpty()) rowsKept++;
    }

    /** The frame is drawn, its models posed from their states since the submits: each must still carry what it did. */
    private void frameDrawn() {
        for (Drawn one : drawn) one.body().expect("at the frame's end", slots(one.state()), one.carried());
        drawn.clear();
    }

    /** A body has just been drawn from {@code state}: it must carry what that body shows now, and nothing else. */
    private void drawn(EntityRenderState state) {
        Minecraft minecraft = Minecraft.getInstance();
        if (over || !inLevel || minecraft.level == null) return;
        if (CombatMarkBadges.MARKS.get(state) != null) drawnMarks.add(CombatMarkBadges.MARKS.get(state));
        for (Body body : List.of(marked, control, mount, rider)) {
            if (minecraft.level.getEntity(body.id) instanceof LivingEntity living && is(state, living)) {
                compare(body, living, state);
                drawn.add(new Drawn(body, state, slots(state)));
                return;
            }
        }
        strays++;
    }

    /** Every slot DigiCube has on an entity's state. */
    private static List<Object> slots(EntityRenderState state) {
        return Arrays.asList(CombatMarkBadges.MARKS.get(state), InkedVisuals.INK.get(state), BurnedVisuals.BURNING.get(state),
                ShockedBodies.SHOCKED.get(state), RiderVisuals.POSE.get(state), RiderVisuals.YAW.get(state), RiderVisuals.LEAN.get(state));
    }

    /** The state names no entity: its type and place do, the bodies standing apart. */
    private static boolean is(EntityRenderState state, Entity entity) {
        return state.entityType == entity.getType()
                && entity.getPosition(state.partialTick).distanceToSqr(state.x, state.y, state.z) < 1.0E-4;
    }

    private static void compare(Body body, LivingEntity living, EntityRenderState state) {
        var marks = CombatMarkBadges.MARKS.get(state);
        Float ink = InkedVisuals.INK.get(state);
        var burning = BurnedVisuals.BURNING.get(state);
        var shocked = ShockedBodies.SHOCKED.get(state);
        var pose = RiderVisuals.POSE.get(state);
        Float yaw = RiderVisuals.YAW.get(state);
        float[] lean = RiderVisuals.LEAN.get(state);
        float burn = BurnedVisuals.burn(living);
        body.expect("marks", marks, CombatMarkBadges.read(living, state.partialTick));
        body.expect("ink", ink, InkedVisuals.ink(living));
        body.expect("burn", burning == null ? 0F : burning.burn(), burn);
        body.expect("burning body", burning == null ? null : burning.seed(), burn <= 0 ? null : living.getId());
        body.expect("shock", shocked, ShockedBodies.shocked(living, state.partialTick));
        var seat = living.getVehicle() instanceof DigimonEntity mount
                && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(mount) instanceof DigimonRenderer renderer
                ? renderer.riderVisual(mount, state.partialTick) : null;
        body.expect("rider pose", pose, seat == null ? null : seat.pose());
        body.expect("rider yaw", yaw, seat == null || Math.abs(seat.yaw()) <= .01F ? null : seat.yaw());
        body.expect("rider lean", Arrays.toString(lean), Arrays.toString(seat == null ? null : seat.lean()));
        body.frames++;
        if (marks != null) body.marks++;
        if (ink != null && ink > 0) body.ink++;
        if (burning != null) body.burn++;
        if (shocked != null) body.shock++;
        if (pose != null) body.pose++;
        if (yaw != null) body.yaw++;
        if (lean != null) body.lean++;
        if (marks == null && ink != null && ink == 0 && burning == null && shocked == null && pose == null && yaw == null
                && lean == null) {
            body.clean++;
            if (body.marks > 0) body.cleared++;
        }
    }

    /**
     * The marked cow's state straight from its renderer, then given to the unmarked cow as a renderer that keeps its
     * states would: first full, then empty of all the first body left; a second state made meanwhile is its own.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private String reused(Minecraft minecraft) {
        Entity first = minecraft.level.getEntity(marked.id), second = minecraft.level.getEntity(control.id);
        EntityRenderer renderer = minecraft.getEntityRenderDispatcher().getRenderer(first);
        EntityRenderState kept = renderer.createRenderState(first, 1);
        boolean full = carried(kept) == 4;
        EntityRenderState other = renderer.createRenderState(second, 1);
        boolean apart = carried(other) == 0 && carried(kept) == 4;
        renderer.extractRenderState(second, kept, 1);
        int left = carried(kept);
        return (full && apart && left == 0 ? "PASS" : "FAIL") + " reused_state: full " + full + ", a second state apart " + apart
                + ", left for the next body " + left;
    }

    /** How many of the marks, ink, burn and shock {@code state} carries. */
    private static int carried(EntityRenderState state) {
        Float ink = InkedVisuals.INK.get(state);
        return (CombatMarkBadges.MARKS.get(state) != null ? 1 : 0) + (ink != null && ink > 0 ? 1 : 0)
                + (BurnedVisuals.BURNING.get(state) != null ? 1 : 0) + (ShockedBodies.SHOCKED.get(state) != null ? 1 : 0);
    }

    private static void cow(ServerLevel level, Body body, double x) {
        Mob cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
        if (cow == null) throw new IllegalStateException("no cow");
        cow.snapTo(x, SceneWorld.Y, COW_Z, 180, 0);
        cow.setNoAi(true);
        cow.setInvulnerable(true);
        body.id = cow.getId();
        level.addFreshEntity(cow);
    }

    /**
     * Server thread: a Greymon of the tamer's, whose seat tips its rider, and the tamer on it. The tamer is in creative with
     * a Digivice, or the party would store a Champion with no form to return to on its first tick and end the ride.
     */
    private void ride(MinecraftServer server) {
        ServerPlayer tamer = StagedTamer.tamer(server);
        tamer.setGameMode(GameType.CREATIVE);
        PartySavedData.get(server).session(tamer.getUUID()).creative = true;
        Digivices.replace(tamer, new ItemStack(DCItems.DIGIVICE));
        DigimonEntity greymon = DCEntityTypes.DIGIMON.create(server.overworld(), EntitySpawnReason.COMMAND);
        if (greymon == null) throw new IllegalStateException("no Greymon");
        greymon.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("greymon")), 20);
        greymon.setOwner(tamer);
        greymon.snapTo(SceneWorld.X, SceneWorld.Y, SceneWorld.Z, SceneWorld.YAW, 0);
        mount.id = greymon.getId();
        server.overworld().addFreshEntity(greymon);
        if (!greymon.giveRide(tamer)) throw new IllegalStateException("the Greymon gave no ride");
    }

    /**
     * Shocks the body {@code id} on this client as of now. Only a shot that strikes does it in the game, and
     * {@link ShockedBodies} keeps who was shocked to itself, so this writes there.
     */
    @SuppressWarnings("unchecked")
    private static void shock(Minecraft minecraft, int id) {
        try {
            var since = ShockedBodies.class.getDeclaredField("SINCE");
            since.setAccessible(true);
            ((Map<Integer, Long>) since.get(null)).put(id, minecraft.level.getGameTime());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("ShockedBodies no longer keeps SINCE", failure);
        }
    }

    /** The marks of the emblem rows on {@code state}, which {@link CombatMarkBadges} keeps to itself, so this reads them there. */
    @SuppressWarnings("unchecked")
    private static List<Object> rows(LevelRenderState state) {
        try {
            var field = CombatMarkBadges.class.getDeclaredField("ROWS");
            field.setAccessible(true);
            List<?> rows = ((RenderDataKey<List<?>>) field.get(null)).get(state);
            List<Object> marks = new ArrayList<>();
            if (rows != null) for (Object row : rows) {
                var read = row.getClass().getDeclaredMethod("marks");
                read.setAccessible(true);
                marks.add(read.invoke(row));
            }
            return marks;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("CombatMarkBadges no longer keeps ROWS", failure);
        }
    }

    private void verdict(Body body, boolean shown) {
        verdict((shown && body.wrong == 0 ? "PASS " : "FAIL ") + body.name + ": " + body.counts());
    }

    private void verdict(String line) {
        cases++;
        if (line.startsWith("FAIL")) failures.add(line);
        Constants.LOG.info("[client-render-data] {}", line);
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
                        Constants.LOG.error("[client-render-data] FAIL {} took over {} ticks; {}: {}; {}: {}", step.what(), step.limit(),
                                marked.name, marked.counts(), rider.name, rider.counts());
                        finish(minecraft);
                    }
                    return;
                }
                step = null;
            }
        } catch (IOException | RuntimeException failure) {
            Constants.LOG.error("[client-scenario] render_data failed while {}", step.what(), failure);
            failures.add(step.what() + ": " + failure);
            finish(minecraft);
        }
    }

    private void finish(Minecraft minecraft) {
        over = true;
        try {
            if (settingsBefore != null) Files.write(CLIENT_SETTINGS, settingsBefore);
            else Files.deleteIfExists(CLIENT_SETTINGS);
        } catch (IOException failure) {
            Constants.LOG.error("[client-scenario] render_data could not put the client settings back", failure);
            failures.add("putting the client settings back: " + failure);
        }
        Constants.LOG.info("[client-scenario] {} render_data cases={} failed={}", failures.isEmpty() ? "PASS" : "FAIL", cases, failures.size());
        minecraft.stop();
    }

    private void add(String what, int limit, Action action) {
        steps.add(new Step(what, limit, action));
    }

    private static Action wait(int ticks) {
        int[] calls = {0};
        return minecraft -> calls[0]++ >= ticks;
    }

    /** Escapes every screen the first join opens (the Partner Link closes on its own Esc) until the tamer is old enough. */
    private static boolean closeFirstJoin(Minecraft minecraft) {
        Screen screen = minecraft.gui.screen();
        if (screen != null) {
            screen.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
            return false;
        }
        return minecraft.player != null && minecraft.player.tickCount >= FIRST_JOIN_TICKS;
    }

    /** Saves the last frame the game drew as {@code render_data/<name>.png}; done when the file is written. */
    private static Action picture(String name) {
        NativeImage[] taken = {null};
        boolean[] asked = {false};
        return minecraft -> {
            if (!asked[0]) {
                asked[0] = true;
                Screenshot.takeScreenshot(minecraft.gameRenderer.mainRenderTarget(), image -> taken[0] = image);
            }
            if (taken[0] == null) return false;
            try (NativeImage image = taken[0]) {
                Path file = minecraft.gameDirectory.toPath().resolve("render_data").resolve(name + ".png");
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
                Constants.LOG.info("[client-render-data] saved {} {}x{}", name, image.getWidth(), image.getHeight());
            }
            return true;
        };
    }

    /** Runs {@code work} once on the integrated server's thread; done when it has run (a failure is thrown). */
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
