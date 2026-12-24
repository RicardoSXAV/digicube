package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.party.PartyManager;
import com.digicube.party.PartySavedData;
import com.digicube.digivice.Digivices;
import com.digicube.platform.Services;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * {@code DIGICUBE_CLIENT_SCENARIO=flower} (development only, inert otherwise): Muchomon's flower habit drawn by the game
 * itself, tick by tick, with its window hidden. In the scenes world ({@link SceneWorld}) a tamer's Muchomon is told to want
 * a flower ({@link DigimonEntity#wantFlower}) beside a poppy; once it heads for it the level is frozen and stepped one tick
 * at a time, and every tick is drawn from {@link #VIEWS} cameras around it, kept in
 * {@code digicube_flower/<view>/<frame>.png}. While the flower is in its hand each view is drawn once more with the hand
 * shown empty ({@link DigimonEntity#previewEmptyHand}): the pixels that differ are the borrowed flower's.
 *
 * <p>It checks what a player would see: on every frame the flower shows once, in the ground or in the hand, never both and
 * never neither ({@code once}); the flower leaves the ground and goes back into it with no jump (the hand's flower stands on
 * the very pixels the ground's did, at the pick and at the planting: {@code pick}, {@code plant}); it stays as bright in the
 * hand as it was in the ground ({@code light}); the habit runs to its end ({@code whole}). Each logs
 * {@code [client-flower] PASS|FAIL <check> ...}; the run ends with {@code [client-scenario] PASS|FAIL flower} and quits.
 */
public final class FlowerScenario {

    private static final String NAME = System.getenv("DIGICUBE_CLIENT_SCENARIO");
    private static final int LOAD_LIMIT = 12_000, WAIT_LIMIT = 1_200;
    /** The tamer's age by which the first join's screens have opened; the Partner Link waits 20 ticks. */
    private static final int FIRST_JOIN_TICKS = 60;
    /** Ticks the client level must stay quiet after a step; frames filmed at most; frames after the habit ends. */
    private static final int QUIET_TICKS = 3, FRAME_LIMIT = 420, AFTER = 6;
    /** Where the poppy grows and where the Muchomon starts, in the scenes world. */
    private static final BlockPos FLOWER = BlockPos.containing(SceneWorld.X + 2, SceneWorld.Y, SceneWorld.Z + 4.5);
    private static final double START_X = SceneWorld.X + 3.5, START_Z = SceneWorld.Z + 2;
    /** The tamer's size: small enough to film from its eyes at the Digimon's own height. */
    private static final double TAMER_SCALE = .35;
    /** Summed RGB a pixel must change by to be the flower's, and to count as changed across a hand-off. */
    private static final int FLOWER_DIFF = 24, SEAM_DIFF = 60;
    /** Least pixels of flower to judge a view by; most share of them changed across a hand-off; least brightness kept. */
    private static final int LEAST_PIXELS = 40;
    private static final double SEAM_SHARE = .2, LIGHT_KEPT = .88;

    /** A camera: degrees from the Digimon's facing (negative to its left), blocks off, eye height over its feet. */
    private record View(String name, float angle, double distance, double eye) {}

    private static final List<View> VIEWS = List.of(
            new View("front", 0, 2.4, .75), new View("left", -90, 2.2, .75), new View("three_quarter", -40, 2.3, 1.05),
            new View("back", -150, 2.4, 1.2), new View("high", -25, 1.9, 2.4), new View("player", 20, 4.6, 1.6));

    private static FlowerScenario run;

    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> failures = new ArrayList<>();
    private Step step;
    private int ticks, checks;
    private boolean over;
    private Path folder;
    private int id = -1;

    /** Filming: the frame, the view and pass drawn next, captures still being read back, and the server's last state. */
    private int frame, view, pending, afterEnd = -1;
    private boolean emptyPass;
    private volatile int serverTick = -1;
    private volatile boolean serverHolds, stepRead;
    private boolean begun, ended, stepping;
    private int quiet;
    private CompletableFuture<?> serverWork;
    /** This frame's pixels per view, the last frame's, and this frame's flower mask per view (null with no flower). */
    private final int[][] shot = new int[VIEWS.size()][], last = new int[VIEWS.size()][];
    private final boolean[][] mask = new boolean[VIEWS.size()][], lastMask = new boolean[VIEWS.size()][];
    private final int[] maskSize = new int[VIEWS.size()], lastMaskSize = new int[VIEWS.size()];
    private final double[] lightRef = new double[VIEWS.size()], lightLeast = new double[VIEWS.size()];
    private final List<String> onceBroken = new ArrayList<>(), seams = new ArrayList<>();
    private boolean groundNow, groundBefore = true, heldBefore;
    private int pickFrame = -1, plantFrame = -1, longestTick = -1;

    private record Step(String what, int limit, Action action) {}

    @FunctionalInterface
    private interface Action {
        boolean run(Minecraft minecraft) throws IOException;
    }

    private FlowerScenario() {
        Arrays.fill(lightLeast, Double.NaN);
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
        add("closing the first join's screens", WAIT_LIMIT, FlowerScenario::closeFirstJoin);
        add("placing the flower and the Muchomon", WAIT_LIMIT, onServer(this::place));
        add("hiding the HUD", WAIT_LIMIT, minecraft -> {
            if (!minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
            return minecraft.level.getEntity(id) != null;
        });
        add("waiting for it to head for the flower", WAIT_LIMIT, onServerUntil(server -> {
            DigimonEntity him = (DigimonEntity) server.overworld().getEntity(id);
            if (him.flowerAt() == null) return false;
            SceneWorld.freeze(server);
            return true;
        }));
        add("filming", FRAME_LIMIT * 40, this::film);
    }

    public static void tick(Minecraft minecraft) {
        if (!"flower".equals(NAME) || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        if (run == null) run = new FlowerScenario();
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
                        Constants.LOG.error("[client-flower] FAIL {} took over {} ticks", step.what(), step.limit());
                        finish(minecraft);
                    }
                    return;
                }
                step = null;
            }
        } catch (IOException | RuntimeException failure) {
            Constants.LOG.error("[client-scenario] flower failed while {}", step.what(), failure);
            failures.add(step.what() + ": " + failure);
            finish(minecraft);
        }
    }

    /** Server thread: a tamer small and flying, a poppy, and its Muchomon a few blocks off, told to want a flower. */
    private void place(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer tamer = server.getPlayerList().getPlayers().getFirst();
        tamer.setGameMode(GameType.CREATIVE);
        tamer.getAbilities().flying = true;
        tamer.onUpdateAbilities();
        tamer.getAttribute(Attributes.SCALE).setBaseValue(TAMER_SCALE);
        // partners come out of the Digivice
        Digivices.replace(tamer, new ItemStack(DCItems.DIGIVICE));
        level.setBlock(FLOWER, Blocks.POPPY.defaultBlockState(), 3);
        DigimonEntity body = DCEntityTypes.DIGIMON.create(level, EntitySpawnReason.COMMAND);
        if (body == null) throw new IllegalStateException("no Digimon");
        body.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("muchomon")), 20);
        body.setPos(START_X, SceneWorld.Y, START_Z);
        DigimonEntity him = PartyManager.live(PartySavedData.get(server), PartyManager.give(tamer, body));
        if (him == null) throw new IllegalStateException("the Muchomon stayed in the Digivice");
        him.snapTo(START_X, SceneWorld.Y, START_Z, 0, 0);
        him.wantFlower();
        id = him.getId();
    }

    /**
     * One frame a call: every view drawn and read back (twice while the flower is in the hand), the frame judged, then the
     * level stepped a tick and left to settle on the client.
     */
    private boolean film(Minecraft minecraft) throws IOException {
        if (folder == null) {
            folder = minecraft.gameDirectory.toPath().resolve("digicube_flower");
            clear(folder);
        }
        if (stepping) {
            stepping(minecraft);
            return false;
        }
        if (pending > 0) return false;
        DigimonEntity him = (DigimonEntity) minecraft.level.getEntity(id);
        if (him == null) throw new IllegalStateException("the Muchomon left the client");
        if (view == 0 && !emptyPass) {
            groundNow = minecraft.level.getBlockState(FLOWER).is(Blocks.POPPY);
            if (serverTick >= 0) begun = true;
        }
        if (view < VIEWS.size()) {
            capture(minecraft, him, view, emptyPass);
            if (emptyPass || !him.heldFlower().isPresent()) { view++; emptyPass = false; }
            else emptyPass = true;
            return false;
        }
        judge(minecraft, him);
        view = 0;
        frame++;
        if (begun && serverTick < 0 && !serverHolds && afterEnd < 0) afterEnd = AFTER;
        boolean done = afterEnd == 0;
        if (afterEnd > 0) afterEnd--;
        if (done || frame >= FRAME_LIMIT) {
            ended = done;
            verdicts();
            return true;
        }
        stepping = true;
        stepRead = false;
        quiet = 0;
        serverWork = minecraft.getSingleplayerServer().submit(() -> {
            MinecraftServer server = minecraft.getSingleplayerServer();
            if (!server.tickRateManager().stepGameIfPaused(1)) throw new IllegalStateException("the level is not frozen");
        });
        return false;
    }

    /** Waits for the step to end on the server, reads the server's state, then leaves the client level a few quiet ticks. */
    private void stepping(Minecraft minecraft) {
        if (serverWork != null) {
            if (!serverWork.isDone()) return;
            serverWork.join();
            serverWork = null;
        }
        if (!stepRead) {
            MinecraftServer server = minecraft.getSingleplayerServer();
            serverWork = server.submit(() -> {
                if (server.tickRateManager().isSteppingForward()) return;
                DigimonEntity him = (DigimonEntity) server.overworld().getEntity(id);
                serverTick = him.flowerTick();
                serverHolds = him.flowerAt() != null;
                longestTick = Math.max(longestTick, serverTick);
                stepRead = true;
            });
            return;
        }
        quiet = minecraft.level.tickRateManager().isSteppingForward() ? 0 : quiet + 1;
        if (quiet >= QUIET_TICKS) stepping = false;
    }

    private void capture(Minecraft minecraft, DigimonEntity him, int index, boolean empty) {
        View v = VIEWS.get(index);
        double facing = Math.toRadians(him.yBodyRot + v.angle());
        double x = him.getX() - Math.sin(facing) * v.distance(), z = him.getZ() + Math.cos(facing) * v.distance();
        var player = minecraft.player;
        double eye = player.getEyeHeight();
        double y = him.getY() + v.eye() - eye;
        double lx = him.getX() - x, ly = him.getY() + .5 - (y + eye), lz = him.getZ() - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-lx, lz));
        float pitch = (float) -Math.toDegrees(Math.atan2(ly, Math.sqrt(lx * lx + lz * lz)));
        player.snapTo(x, y, z, yaw, pitch);
        player.setYHeadRot(yaw);
        player.setOldPosAndRot();
        player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        pending++;
        him.previewEmptyHand(empty);
        try {
            SceneFrame.capture(minecraft, SceneFrame.POINTER_X, SceneFrame.POINTER_Y, false, image -> taken(image, index, empty));
        } finally {
            him.previewEmptyHand(false);
        }
    }

    private void taken(NativeImage image, int index, boolean empty) {
        try (image) {
            int[] pixels = image.getPixels();
            if (empty) {
                boolean[] m = new boolean[pixels.length];
                int n = 0;
                for (int i = 0; i < pixels.length; i++) {
                    if (differ(pixels[i], shot[index][i]) > FLOWER_DIFF) { m[i] = true; n++; }
                }
                mask[index] = m;
                maskSize[index] = n;
            } else {
                shot[index] = pixels;
                mask[index] = null;
                maskSize[index] = 0;
                Path file = folder.resolve(VIEWS.get(index).name()).resolve(String.format(Locale.ROOT, "%03d.png", frame));
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
            }
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        } finally {
            pending--;
        }
    }

    /** This frame against the rules, then it becomes the last one. */
    private void judge(Minecraft minecraft, DigimonEntity him) {
        int seen = Arrays.stream(maskSize).max().orElse(0);
        boolean held = seen > 0;
        Constants.LOG.info("[client-flower] frame {} flower tick {} ground {} hand {} px", frame, serverTick, groundNow, seen);
        if (groundNow == held) onceBroken.add("frame " + frame + (held ? " both" : " neither"));
        if (held && !heldBefore && groundBefore && !groundNow) {
            pickFrame = frame;
            for (int v = 0; v < VIEWS.size(); v++) {
                seam("pick", v, last[v], shot[v], mask[v], maskSize[v]);
                if (maskSize[v] >= LEAST_PIXELS) lightRef[v] = bright(last[v], mask[v]);
            }
        }
        if (!held && heldBefore && groundNow && !groundBefore) {
            plantFrame = frame;
            for (int v = 0; v < VIEWS.size(); v++) seam("plant", v, shot[v], last[v], lastMask[v], lastMaskSize[v]);
        }
        if (held) for (int v = 0; v < VIEWS.size(); v++) {
            if (lightRef[v] > 0 && maskSize[v] >= LEAST_PIXELS) {
                double kept = bright(shot[v], mask[v]) / lightRef[v];
                if (Double.isNaN(lightLeast[v]) || kept < lightLeast[v]) lightLeast[v] = kept;
            }
        }
        for (int v = 0; v < VIEWS.size(); v++) {
            last[v] = shot[v];
            lastMask[v] = mask[v];
            lastMaskSize[v] = maskSize[v];
        }
        groundBefore = groundNow;
        heldBefore = held;
    }

    /** How much of the flower's pixels ({@code where}) changed from the ground's frame to the hand's (or back). */
    private void seam(String when, int v, int[] ground, int[] hand, boolean[] where, int size) {
        if (ground == null || where == null || size < LEAST_PIXELS) {
            seams.add(when + " " + VIEWS.get(v).name() + " unseen");
            return;
        }
        int changed = 0;
        for (int i = 0; i < where.length; i++) if (where[i] && differ(ground[i], hand[i]) > SEAM_DIFF) changed++;
        double share = changed / (double) size;
        seams.add(String.format(Locale.ROOT, "%s %s %.2f of %d px%s", when, VIEWS.get(v).name(), share, size, share > SEAM_SHARE ? " JUMPS" : ""));
    }

    private void verdicts() {
        verdict("once", onceBroken.isEmpty(), onceBroken.isEmpty() ? "the flower showed once on every frame" : String.join(", ", onceBroken.subList(0, Math.min(8, onceBroken.size()))));
        List<String> pick = seams.stream().filter(s -> s.startsWith("pick")).toList(), plant = seams.stream().filter(s -> s.startsWith("plant")).toList();
        verdict("pick", pickFrame >= 0 && judged(pick) >= 2 && pick.stream().noneMatch(s -> s.endsWith("JUMPS")), "frame " + pickFrame + ": " + String.join("; ", pick));
        verdict("plant", plantFrame >= 0 && judged(plant) >= 2 && plant.stream().noneMatch(s -> s.endsWith("JUMPS")), "frame " + plantFrame + ": " + String.join("; ", plant));
        List<String> light = new ArrayList<>();
        int judged = 0;
        boolean dim = false;
        for (int v = 0; v < VIEWS.size(); v++) {
            if (Double.isNaN(lightLeast[v])) continue;
            judged++;
            dim |= lightLeast[v] < LIGHT_KEPT;
            light.add(String.format(Locale.ROOT, "%s %.2f", VIEWS.get(v).name(), lightLeast[v]));
        }
        verdict("light", judged >= 2 && !dim, "least brightness kept in the hand: " + String.join(", ", light));
        verdict("whole", ended && longestTick >= 130, "longest flower tick " + longestTick + ", " + frame + " frames");
    }

    private static long judged(List<String> seams) {
        return seams.stream().filter(s -> !s.endsWith("unseen")).count();
    }

    private void verdict(String check, boolean pass, String detail) {
        checks++;
        if (!pass) failures.add(check);
        Constants.LOG.info("[client-flower] {} {} {}", pass ? "PASS" : "FAIL", check, detail);
    }

    /** The bright end of the flower's pixels: the 90th percentile of their strongest channel. */
    private static double bright(int[] pixels, boolean[] where) {
        int[] values = new int[pixels.length];
        int n = 0;
        for (int i = 0; i < pixels.length; i++) {
            if (!where[i]) continue;
            int p = pixels[i];
            values[n++] = Math.max(ARGB.red(p), Math.max(ARGB.green(p), ARGB.blue(p)));
        }
        if (n == 0) return 0;
        Arrays.sort(values, 0, n);
        return values[(int) (n * .9)];
    }

    private static int differ(int a, int b) {
        return Math.abs(ARGB.red(a) - ARGB.red(b)) + Math.abs(ARGB.green(a) - ARGB.green(b)) + Math.abs(ARGB.blue(a) - ARGB.blue(b));
    }

    private void finish(Minecraft minecraft) {
        over = true;
        Constants.LOG.info("[client-scenario] {} flower checks={} failed={}", failures.isEmpty() ? "PASS" : "FAIL", checks, failures.size());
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

    private static Action onServerUntil(Predicate<MinecraftServer> test) {
        CompletableFuture<?>[] pending = {null};
        boolean[] held = {false};
        return minecraft -> {
            MinecraftServer server = minecraft.getSingleplayerServer();
            if (server == null) throw new IllegalStateException("no integrated server");
            if (pending[0] == null || pending[0].isDone()) {
                if (pending[0] != null) pending[0].join();
                if (held[0]) return true;
                pending[0] = server.submit(() -> {
                    held[0] = test.test(server);
                });
            }
            return false;
        };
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
