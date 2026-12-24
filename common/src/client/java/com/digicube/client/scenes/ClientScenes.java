package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.dev.DumpJson;
import com.digicube.platform.Services;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * {@code DIGICUBE_CLIENT_SCENARIO=scenes} (development only, inert otherwise): renders every scene of
 * {@link SceneGroups} into {@code digicube_scenes/<group>/<scene>.png} in the game directory, the same pixels on every
 * run of one build, then quits. {@code MixinMinecraft} runs it at the end of each client tick, so no loader adds a hook.
 *
 * <p>Once the title screen is up it empties the folder, holds the frame ({@link SceneFrame}) and pins the options, runs
 * the title scenes, then makes the scenes world ({@link SceneWorld}): joins it, stages the server, closes what the
 * first join opens (the Partner Link) with its own Esc, waits for the view to be drawn, freezes the level and runs the
 * world scenes. Each scene is staged, settles, and is captured, logging {@code [client-scenario] scene <group>/<scene>
 * <sha256 of the pixels>}. The run ends with {@code [client-scenario] PASS scenes <count> <sha256 of the scene lines>},
 * or {@code [client-scenario] FAIL scenes <scene> <reason>} at the first step that fails or runs past its limit.
 */
public final class ClientScenes {

    /** The folder in the game directory the images go to; a run empties it first. */
    public static final String FOLDER = "digicube_scenes";
    private static final String NAME = System.getenv("DIGICUBE_CLIENT_SCENARIO");
    /** Tick limits: the game's own start and the world's creation, and every other wait. */
    private static final int LOAD_LIMIT = 12_000;
    private static final int WAIT_LIMIT = 1_200;
    /** Ticks after pinning the options before a reload they caused is looked for. */
    private static final int PIN_TICKS = 5;
    /** The tamer's age by which the first join's screens have opened; the Partner Link waits 20 ticks. */
    private static final int FIRST_JOIN_TICKS = 60;
    /** Ticks the view must stay drawn with no chunk arriving before the level freezes. */
    private static final int LOADED_TICKS = 40;
    /** Ticks between the freeze and the first world scene. */
    private static final int FROZEN_TICKS = 20;

    private static ClientScenes run;

    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> lines = new ArrayList<>();
    private Step step;
    private SceneContext currentContext;
    private int ticks;
    private boolean over;

    private ClientScenes(List<Scene> scenes) {
        var device = RenderSystem.getDevice().getDeviceInfo();
        Constants.LOG.info("[client-scenario] scenes graphics backend={} vendor={} device={} driver={}",
                device.backendName(), device.vendorName(), device.name(), device.driverInfo());
        add("setup/title", "waiting for the title screen", LOAD_LIMIT, ClientScenes::titleUp);
        add("setup/title", "emptying " + FOLDER, WAIT_LIMIT, minecraft -> {
            clearFolder(minecraft);
            return true;
        });
        add("setup/options", "pinning the options", WAIT_LIMIT, pinOptions());
        for (Scene scene : scenes) if (!scene.inWorld()) addScene(scene);
        if (scenes.stream().anyMatch(Scene::inWorld)) {
            add("setup/world", "creating the scenes world", WAIT_LIMIT, minecraft -> {
                SceneWorld.create(minecraft);
                return true;
            });
            add("setup/world", "joining the scenes world", LOAD_LIMIT, SceneWorld::joined);
            add("setup/world", "staging the server", WAIT_LIMIT, onServer(SceneWorld::stage));
            add("setup/world", "closing the first join's screens", WAIT_LIMIT, ClientScenes::closeFirstJoin);
            add("setup/world", "drawing the view", LOAD_LIMIT, loaded());
            Action freeze = onServer(SceneWorld::freeze);
            add("setup/world", "freezing the level", WAIT_LIMIT,
                    minecraft -> freeze.run(minecraft) && minecraft.level.tickRateManager().isFrozen());
            add("setup/world", "settling the frozen level", WAIT_LIMIT, settle(FROZEN_TICKS));
            for (Scene scene : scenes) if (scene.inWorld()) addScene(scene);
            if ("1".equals(System.getenv("DIGICUBE_HOOK_DIAGNOSTICS")))
                add("diagnostics/hooks", "observing loaded client hooks", WAIT_LIMIT, ClientHookDiagnostics::run);
            if ("1".equals(System.getenv("DIGICUBE_SCREEN_FIRE_DIAGNOSTICS")))
                add("diagnostics/screen-fire", "observing isolated screen effects", WAIT_LIMIT, ScreenFireDiagnostic::run);
            if ("1".equals(System.getenv("DIGICUBE_SUBMIT_ROUTING_DIAGNOSTICS")))
                add("diagnostics/submit-routing", "observing isolated submit routing", WAIT_LIMIT, ClientSubmitRoutingDiagnostics::run);
            if ("1".equals(System.getenv("DIGICUBE_CUBE_HOOK_DIAGNOSTICS")))
                add("diagnostics/cube-hook", "observing native cube compilation", WAIT_LIMIT, CubeHookDiagnostics::run);
        }
    }

    public static void tick(Minecraft minecraft) {
        if (!"scenes".equals(NAME) || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        if (run == null) run = new ClientScenes(SceneGroups.all());
        run.advance(minecraft);
    }

    /** Gives a scene input before vanilla ticks a newly opened screen; inert outside an active scenes run. */
    public static void beforeScreenTick() {
        if (run != null && !run.over && run.currentContext != null) run.currentContext.prepareScreenTick();
    }

    /** Rejects presentation sampling outside a development scene on the client thread. */
    public static void requirePresentationThread() {
        if (!"scenes".equals(NAME) || !Services.PLATFORM.isDevelopmentEnvironment()
                || run == null || run.over || run.step == null || !Minecraft.getInstance().isSameThread()) {
            throw new IllegalStateException("presentation sampling requires an active development scene on the client thread");
        }
    }

    /** Runs the current step, and the next ones while each finishes at once; one call per client tick. */
    private void advance(Minecraft minecraft) {
        if (over) return;
        SceneFrame.hold(minecraft);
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
                        fail(minecraft, step.scene(), step.what() + " took over " + step.limit() + " ticks (screen "
                                + name(minecraft.gui.screen()) + ", overlay " + name(minecraft.gui.overlay()) + ")");
                    }
                    return;
                }
                step = null;
            }
        } catch (IOException | RuntimeException failure) {
            Constants.LOG.error("[client-scenario] scenes failed while {}", step.what(), failure);
            fail(minecraft, step.scene(), step.what() + ": " + failure);
        }
    }

    private void addScene(Scene scene) {
        SceneContext[] context = new SceneContext[1];
        add(scene.id(), "staging", WAIT_LIMIT, minecraft -> {
            if (context[0] == null) {
                context[0] = new SceneContext(minecraft);
                scene.stage().stage(context[0]);
                currentContext = context[0];
            }
            return context[0].settled();
        });
        add(scene.id(), "settling", WAIT_LIMIT, settle(scene.settleTicks()));
        NativeImage[] taken = new NativeImage[1];
        boolean[] asked = new boolean[1];
        add(scene.id(), "capturing", WAIT_LIMIT, minecraft -> {
            if (!asked[0]) {
                asked[0] = true;
                context[0].render(() -> {
                    if (scene.inWorld()) context[0].pinCamera();
                    SceneFrame.capture(minecraft, context[0].pointerX(), context[0].pointerY(),
                            context[0].clockHeld(), image -> taken[0] = image);
                });
                return false;
            }
            if (taken[0] == null) return false;
            try (NativeImage frame = taken[0]) {
                if (!write(minecraft, scene, frame, context[0])) {
                    taken[0] = null;
                    asked[0] = false;
                    return false;
                }
            }
            context[0].captured();
            currentContext = null;
            return true;
        });
    }

    /** Writes and checks the image the scene keeps of {@code frame}; false, with nothing written, when it is to be drawn again. */
    private boolean write(Minecraft minecraft, Scene scene, NativeImage frame, SceneContext context) throws IOException {
        if (frame.getWidth() != SceneFrame.WIDTH || frame.getHeight() != SceneFrame.HEIGHT) {
            throw new IllegalStateException("captured " + frame.getWidth() + "x" + frame.getHeight() + ", not "
                    + SceneFrame.WIDTH + "x" + SceneFrame.HEIGHT);
        }
        NativeImage image = context.kept(frame);
        try {
            if (context.redraws(image)) return false;
            write(minecraft, scene, image);
            String problem = context.problem(image);
            if (problem != null) throw new IllegalStateException(problem);
            return true;
        } finally {
            if (image != frame) image.close();
        }
    }

    private void write(Minecraft minecraft, Scene scene, NativeImage image) throws IOException {
        ByteBuffer pixels = image.getPixelBytes();
        byte[] bytes = new byte[pixels.remaining()];
        pixels.get(bytes);
        String hash = DumpJson.sha256(bytes);
        Path file = folder(minecraft).resolve(scene.group()).resolve(scene.name() + ".png");
        Files.createDirectories(file.getParent());
        image.writeToFile(file);
        lines.add(scene.id() + " " + hash);
        Constants.LOG.info("[client-scenario] scene {} {}", scene.id(), hash);
    }

    private void finish(Minecraft minecraft) {
        over = true;
        Constants.LOG.info("[client-scenario] PASS scenes {} {}", lines.size(), DumpJson.sha256(String.join("\n", lines)));
        minecraft.stop();
    }

    private void fail(Minecraft minecraft, String scene, String reason) {
        over = true;
        Constants.LOG.error("[client-scenario] FAIL scenes {} {}", scene, reason);
        minecraft.stop();
    }

    private void add(String scene, String what, int limit, Action action) {
        steps.add(new Step(scene, what, limit, action));
    }

    private static String name(Object shown) {
        return shown == null ? "none" : shown.getClass().getSimpleName();
    }

    private static boolean titleUp(Minecraft minecraft) {
        return minecraft.gui.overlay() == null && minecraft.gui.screen() != null && minecraft.isGameLoadFinished();
    }

    private static Path folder(Minecraft minecraft) {
        return minecraft.gameDirectory.toPath().resolve(FOLDER);
    }

    private static void clearFolder(Minecraft minecraft) throws IOException {
        Path folder = folder(minecraft);
        if (!Files.exists(folder)) return;
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }

    /** Pins the options once, then waits out the resource reload a changed language starts. */
    private static Action pinOptions() {
        int[] waited = {-1};
        return minecraft -> {
            if (waited[0] < 0) SceneFrame.pinOptions(minecraft);
            return ++waited[0] > PIN_TICKS && titleUp(minecraft);
        };
    }

    /** Escapes every screen the first join opens (the Partner Link closes on its own Esc) until the tamer is old enough. */
    private static boolean closeFirstJoin(Minecraft minecraft) {
        Screen screen = minecraft.gui.screen();
        if (screen != null) {
            Constants.LOG.info("[client-scenario] scenes closing {} with Esc", screen.getClass().getSimpleName());
            screen.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
            return false;
        }
        if (minecraft.player == null || minecraft.player.tickCount < FIRST_JOIN_TICKS) return false;
        minecraft.gui.toastManager().clear();
        return true;
    }

    /** The view is drawn: no section left to compile and no chunk arriving, for a while. */
    private static Action loaded() {
        int[] still = {0};
        int[] chunks = {-1};
        return minecraft -> {
            int count = minecraft.level.getChunkSource().getLoadedChunksCount();
            still[0] = count > 0 && count == chunks[0] && minecraft.levelRenderer.hasRenderedAllSections() ? still[0] + 1 : 0;
            chunks[0] = count;
            return still[0] >= LOADED_TICKS;
        };
    }

    /** Done on the call {@code ticks} client ticks after its first. */
    private static Action settle(int ticks) {
        int[] calls = {0};
        return minecraft -> calls[0]++ >= ticks;
    }

    /** Runs {@code work} once on the integrated server's thread; done when it has run (a failure is thrown). */
    private static Action onServer(Consumer<MinecraftServer> work) {
        AtomicReference<CompletableFuture<Void>> done = new AtomicReference<>();
        return minecraft -> {
            if (done.get() == null) {
                MinecraftServer server = minecraft.getSingleplayerServer();
                if (server == null) throw new IllegalStateException("no integrated server");
                done.set(server.submit(() -> work.accept(server)));
            }
            if (!done.get().isDone()) return false;
            done.get().join();
            return true;
        };
    }

    private record Step(String scene, String what, int limit, Action action) {}

    /** One step's work for this tick: true once the step is over. */
    @FunctionalInterface
    private interface Action {
        boolean run(Minecraft minecraft) throws IOException;
    }
}
