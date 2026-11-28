package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.digimon.CombatMark;
import com.digicube.entity.CombatMarkState;
import com.digicube.entity.DigimonEntity;
import com.digicube.platform.Services;
import com.digicube.registry.DCEffects;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * {@code DIGICUBE_CLIENT_SCENARIO=marks} (development only, inert otherwise): the combat marks as a client receives
 * them. It makes the scenes world ({@link SceneWorld}), joins it and stages it, then on the integrated server Burns
 * bodies the way a Digimon's fire does ({@link DigimonEntity#scorch}) and reads every frame on the client: a cow whose
 * fire runs out, one doused by water, one put out as a dousing shot does it, and the tamer itself (the view's fire);
 * then a cow Inked and Exposed, whose emblems show and then clear; last, an Inked cow out of the tamer's tracking range
 * comes back beside it and is paired again, three times. A Burned body must never be drawn under vanilla's fire with
 * its Burn gone (the Burn's renderers hide vanilla's fire only while the Burn lasts), nor carry a Burn while not alight:
 * the fire flag and the readouts reach the client together. A body paired again must reach the client with its marks,
 * and no readout may reach the client before the body does (the loader logs a warning naming an attachment). Each case
 * logs {@code [client-marks] PASS|FAIL <case> ...}; the run ends with {@code [client-scenario] PASS|FAIL marks
 * cases=<n> failed=<n>} and quits. {@code MixinMinecraft} runs it at the end of each client tick and at the start of each frame.
 */
public final class MarksScenario {

    private static final String NAME = System.getenv("DIGICUBE_CLIENT_SCENARIO");
    /** Tick limits: the game's start and the world's creation, and every other wait. */
    private static final int LOAD_LIMIT = 12_000;
    private static final int WAIT_LIMIT = 600;
    /** The tamer's age by which the first join's screens have opened; the Partner Link waits 20 ticks. */
    private static final int FIRST_JOIN_TICKS = 60;
    /** Ticks a body must stay out, with no Burn, before its case ends; ticks a new body gets to reach the client. */
    private static final int OUT_TICKS = 10, ARRIVE_TICKS = 20;
    /** Ticks the water stands before it is taken away again. */
    private static final int WATER_TICKS = 10;
    /** The Inked and Exposed case's effects, in ticks. */
    private static final int MARK_TICKS = 60;
    /** The pairing case: where its cow waits out of the tamer's tracking range, in a chunk kept loaded, and comes back to. */
    private static final double FAR_X = 408.5, NEAR_X = 0.5, PAIRING_Z = 4.5;
    /** The pairing case's cycles, its Inked in ticks, and the ticks the cow stays out of range and then beside the tamer. */
    private static final int PAIRING_CYCLES = 3, PAIRING_INK_TICKS = 100, FAR_TICKS = 15, NEAR_TICKS = 20;

    private static MarksScenario run;

    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> failures = new ArrayList<>();
    private Step step;
    private int ticks, cases;
    private boolean over;
    /** The case whose body the frames read; null between cases. */
    private Watch watch;

    private enum Douse { NONE, WATER, SHOT }

    private record Step(String what, int limit, Action action) {}

    @FunctionalInterface
    private interface Action {
        boolean run(Minecraft minecraft) throws IOException;
    }

    private MarksScenario() {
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
        add("closing the first join's screens", WAIT_LIMIT, MarksScenario::closeFirstJoin);
        burnCase("burn_out", 2.5, 4.5, 60, Douse.NONE, false);
        burnCase("water", 10.5, 6.5, 200, Douse.WATER, false);
        burnCase("shot", -2.5, 4.5, 200, Douse.SHOT, false);
        burnCase("view", 0, 0, 60, Douse.NONE, true);
        markCase();
        pairingCase();
    }

    public static void tick(Minecraft minecraft) {
        if (!"marks".equals(NAME) || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        if (run == null) run = new MarksScenario();
        run.advance(minecraft);
    }

    /** The start of a frame: the state the last packets left is what this frame draws. */
    public static void frame(Minecraft minecraft) {
        if (run != null && run.watch != null && minecraft.level != null) run.watch.frame(minecraft);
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
                        Constants.LOG.error("[client-marks] FAIL {} took over {} ticks", step.what(), step.limit());
                        finish(minecraft);
                    }
                    return;
                }
                step = null;
            }
        } catch (IOException | RuntimeException failure) {
            Constants.LOG.error("[client-scenario] marks failed while {}", step.what(), failure);
            failures.add(step.what() + ": " + failure);
            finish(minecraft);
        }
    }

    /** A body set alight by a Digimon's fire for {@code fireTicks}, put out by {@code douse} or left to burn out. */
    private void burnCase(String name, double x, double z, int fireTicks, Douse douse, boolean tamer) {
        Watch case_ = new Watch(name, tamer);
        add(name + ": placing the body", WAIT_LIMIT, onServer(server -> {
            ServerLevel level = server.overworld();
            LivingEntity body;
            if (tamer) {
                body = server.getPlayerList().getPlayers().getFirst();
            } else {
                Mob cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
                if (cow == null) throw new IllegalStateException("no cow");
                cow.snapTo(x, SceneWorld.Y, z, 180, 0);
                cow.setNoAi(true);
                cow.setInvulnerable(true);
                level.addFreshEntity(cow);
                body = cow;
            }
            case_.id = body.getId();
        }));
        add(name + ": letting the body reach the client", WAIT_LIMIT, wait(ARRIVE_TICKS));
        add(name + ": watching its frames", WAIT_LIMIT, watching(case_));
        add(name + ": setting it alight", WAIT_LIMIT, onServer(server ->
                DigimonEntity.scorch((LivingEntity) server.overworld().getEntity(case_.id), fireTicks)));
        if (douse != Douse.NONE) {
            add(name + ": letting it burn", WAIT_LIMIT, minecraft -> case_.seen > 0 && case_.ticks++ >= 30);
            add(name + ": dousing it", WAIT_LIMIT, onServer(server -> {
                Entity body = server.overworld().getEntity(case_.id);
                if (douse == Douse.SHOT) body.extinguishFire();
                else server.overworld().setBlock(BlockPos.containing(body.position()), Blocks.WATER.defaultBlockState(), 3);
            }));
        }
        add(name + ": watching the fire go out", fireTicks + WAIT_LIMIT, minecraft -> case_.out(minecraft) >= OUT_TICKS);
        add(name + ": done watching", WAIT_LIMIT, watching(null));
        add(name + ": clearing up", WAIT_LIMIT, onServer(server -> {
            Entity body = server.overworld().getEntity(case_.id);
            if (douse == Douse.WATER) server.overworld().setBlock(BlockPos.containing(body.position()), Blocks.AIR.defaultBlockState(), 3);
            if (!tamer) body.discard();
        }));
        if (douse == Douse.WATER) add(name + ": letting the water dry", WAIT_LIMIT, wait(WATER_TICKS * 4));
        add(name + ": verdict", WAIT_LIMIT, minecraft -> {
            verdict(case_.burnVerdict(fireTicks, douse));
            return true;
        });
    }

    /** A cow Inked and Exposed: both emblems show on the client, and both clear once the effects end. */
    private void markCase() {
        Watch case_ = new Watch("ink_exposed", false);
        add("ink_exposed: placing the body", WAIT_LIMIT, onServer(server -> {
            ServerLevel level = server.overworld();
            Mob cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
            if (cow == null) throw new IllegalStateException("no cow");
            cow.snapTo(0.5, SceneWorld.Y, 5.5, 180, 0);
            cow.setNoAi(true);
            cow.setInvulnerable(true);
            level.addFreshEntity(cow);
            case_.id = cow.getId();
        }));
        add("ink_exposed: letting the body reach the client", WAIT_LIMIT, wait(ARRIVE_TICKS));
        add("ink_exposed: watching its frames", WAIT_LIMIT, watching(case_));
        add("ink_exposed: marking it", WAIT_LIMIT, onServer(server -> {
            LivingEntity body = (LivingEntity) server.overworld().getEntity(case_.id);
            body.addEffect(new MobEffectInstance(DCEffects.INKED, MARK_TICKS));
            body.addEffect(new MobEffectInstance(DCEffects.EXPOSED, MARK_TICKS));
        }));
        add("ink_exposed: watching the marks clear", MARK_TICKS + WAIT_LIMIT, minecraft -> case_.cleared(minecraft) >= OUT_TICKS);
        add("ink_exposed: done watching", WAIT_LIMIT, watching(null));
        add("ink_exposed: clearing up", WAIT_LIMIT, onServer(server -> server.overworld().getEntity(case_.id).discard()));
        add("ink_exposed: verdict", WAIT_LIMIT, minecraft -> {
            verdict(case_.markVerdict());
            return true;
        });
    }

    /**
     * A cow in a chunk kept loaded out of the tamer's tracking range is Inked there, then brought beside the tamer, where
     * the tracker pairs it with the client again; three cycles. Its readouts drain every tick, so each pairing finds them
     * changed since their last send. The client must lose the cow while it is away and have it back, Inked, each time,
     * and no warning or error naming an attachment may be logged meanwhile: a readout sent before the body's spawn packet
     * reaches a client that does not know the body yet, and the loader warns of it.
     */
    private void pairingCase() {
        int[] id = {-1};
        int[] away = {0}, back = {0};
        List<String> inks = new ArrayList<>();
        AttachmentWarnings warnings = new AttachmentWarnings();
        int chunkX = BlockPos.containing(FAR_X, SceneWorld.Y, PAIRING_Z).getX() >> 4;
        int chunkZ = BlockPos.containing(FAR_X, SceneWorld.Y, PAIRING_Z).getZ() >> 4;
        add("pairing: placing the body out of range", WAIT_LIMIT, onServer(server -> {
            ServerLevel level = server.overworld();
            level.setChunkForced(chunkX, chunkZ, true);
            Mob cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
            if (cow == null) throw new IllegalStateException("no cow");
            cow.snapTo(FAR_X, SceneWorld.Y, PAIRING_Z, 180, 0);
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.setInvulnerable(true);
            level.addFreshEntity(cow);
            id[0] = cow.getId();
        }));
        add("pairing: loading the body out of range", WAIT_LIMIT,
                onServerUntil(server -> server.overworld().getEntity(id[0]) != null));
        add("pairing: listening for attachment warnings", WAIT_LIMIT, minecraft -> {
            warnings.listen();
            return true;
        });
        for (int cycle = 1; cycle <= PAIRING_CYCLES; cycle++) {
            String name = "pairing: cycle " + cycle;
            add(name + ", Inking the body out of range", WAIT_LIMIT, onServer(server -> {
                LivingEntity cow = (LivingEntity) server.overworld().getEntity(id[0]);
                cow.teleportTo(FAR_X, SceneWorld.Y, PAIRING_Z);
                cow.addEffect(new MobEffectInstance(DCEffects.INKED, PAIRING_INK_TICKS));
            }));
            add(name + ", waiting out of range", WAIT_LIMIT, wait(FAR_TICKS));
            add(name + ", away", WAIT_LIMIT, minecraft -> {
                if (minecraft.level.getEntity(id[0]) == null) away[0]++;
                return true;
            });
            add(name + ", bringing the body beside the tamer", WAIT_LIMIT, onServer(server ->
                    server.overworld().getEntity(id[0]).teleportTo(NEAR_X, SceneWorld.Y, PAIRING_Z)));
            add(name + ", waiting beside the tamer", WAIT_LIMIT, wait(NEAR_TICKS));
            add(name + ", back", WAIT_LIMIT, minecraft -> {
                float ink = minecraft.level.getEntity(id[0]) instanceof CombatMarkState marks
                        ? CombatMarkState.inkRemaining(marks.digicube$marks()) : -1;
                if (ink > 0) back[0]++;
                inks.add(String.format(Locale.ROOT, "%.2f", ink));
                return true;
            });
        }
        add("pairing: done listening", WAIT_LIMIT, minecraft -> {
            warnings.close();
            return true;
        });
        add("pairing: clearing up", WAIT_LIMIT, onServer(server -> {
            ServerLevel level = server.overworld();
            level.getEntity(id[0]).discard();
            level.setChunkForced(chunkX, chunkZ, false);
        }));
        add("pairing: verdict", WAIT_LIMIT, minecraft -> {
            List<String> seen = warnings.seen();
            boolean pass = away[0] == PAIRING_CYCLES && back[0] == PAIRING_CYCLES && warnings.heard() && seen.isEmpty();
            verdict((pass ? "PASS" : "FAIL") + " pairing: " + PAIRING_CYCLES + " cycles, away from the client in "
                    + away[0] + ", back Inked in " + back[0] + " (ink " + String.join(", ", inks) + "); log heard "
                    + warnings.heard() + ", attachment warnings " + seen.size()
                    + (seen.isEmpty() ? "" : ": " + String.join(" | ", seen)));
            return true;
        });
    }

    private void verdict(String line) {
        cases++;
        if (line.startsWith("FAIL")) failures.add(line);
        Constants.LOG.info("[client-marks] {}", line);
    }

    private void finish(Minecraft minecraft) {
        over = true;
        Constants.LOG.info("[client-scenario] {} marks cases={} failed={}", failures.isEmpty() ? "PASS" : "FAIL", cases, failures.size());
        minecraft.stop();
    }

    private void add(String what, int limit, Action action) {
        steps.add(new Step(what, limit, action));
    }

    /** The frames read {@code case_}'s body from now on (none, for null); set on the client's own thread. */
    private Action watching(Watch case_) {
        return minecraft -> {
            watch = case_;
            return true;
        };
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

    /** Asks the integrated server, on its own thread, each client tick until {@code test} holds there. */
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

    /**
     * Every warning or error naming an attachment, logged on any thread while it listens: a loader's warning that a client
     * got an attachment for a body it does not know. It must hear its own cue first, so a capture that misses the game's
     * log cannot pass.
     */
    private static final class AttachmentWarnings extends AbstractAppender {
        private static final String NAME = "DigiCubeClientMarksAttachments";
        private static final String CUE = "[client-marks] pairing: listening for attachment warnings";
        private final List<String> seen = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean heard;

        private AttachmentWarnings() {
            super(NAME, null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            String message = event.getMessage().getFormattedMessage();
            if (CUE.equals(message)) heard = true;
            if (event.getLevel().isMoreSpecificThan(Level.WARN)
                    && (message.toLowerCase(Locale.ROOT).contains("attachment")
                    || String.valueOf(event.getLoggerName()).toLowerCase(Locale.ROOT).contains("attachment")))
                seen.add(message.replace('\n', ' '));
        }

        private void listen() {
            start();
            LoggerContext context = LoggerContext.getContext(false);
            context.getConfiguration().getRootLogger().addAppender(this, Level.INFO, null);
            context.updateLoggers();
            Constants.LOG.info(CUE);
        }

        private void close() {
            LoggerContext context = LoggerContext.getContext(false);
            context.getConfiguration().getRootLogger().removeAppender(NAME);
            context.updateLoggers();
            stop();
        }

        private boolean heard() {
            return heard;
        }

        private List<String> seen() {
            synchronized (seen) {
                return List.copyOf(seen);
            }
        }
    }

    /** One body's frames on the client. */
    private static final class Watch {
        private final String name;
        private final boolean tamer;
        private int id = -1;
        /** Frames read; frames showing Burn, and the Burn emblem by the badges' rule; frames that broke the rule. */
        private int frames, seen, emblem, vanillaFire, unlitBurn, ticks;
        private int inked, exposed, outTicks;

        private Watch(String name, boolean tamer) {
            this.name = name;
            this.tamer = tamer;
        }

        private LivingEntity body(Minecraft minecraft) {
            return minecraft.level != null && minecraft.level.getEntity(id) instanceof LivingEntity living ? living : null;
        }

        private void frame(Minecraft minecraft) {
            LivingEntity body = body(minecraft);
            if (body == null) return;
            int marks = ((CombatMarkState) body).digicube$marks(), marks2 = ((CombatMarkState) body).digicube$marks2();
            float burn = CombatMarkState.burnRemaining(marks2);
            List<CombatMark> shown = CombatMark.showing(marks, marks2);
            // What the renderers decide on: vanilla's fire over the body (its view's, for the tamer) shows unless Burned.
            boolean fire = tamer ? body.isOnFire() : body.displayFireAnimation();
            frames++;
            if (burn > 0) seen++;
            if (shown.contains(CombatMark.BURN)) emblem++;
            if (fire && burn <= 0) vanillaFire++;
            if (burn > 0 && !body.isOnFire()) unlitBurn++;
            if (shown.contains(CombatMark.INKED)) inked++;
            if (shown.contains(CombatMark.EXPOSED)) exposed++;
        }

        /** Client ticks the Burned body has been out with no Burn left, once it was seen Burned. */
        private int out(Minecraft minecraft) {
            LivingEntity body = body(minecraft);
            boolean out = body != null && seen > 0 && !body.isOnFire()
                    && CombatMarkState.burnRemaining(((CombatMarkState) body).digicube$marks2()) <= 0;
            return outTicks = out ? outTicks + 1 : 0;
        }

        /** Client ticks the marked body has shown no mark, once both were seen. */
        private int cleared(Minecraft minecraft) {
            LivingEntity body = body(minecraft);
            boolean clear = body != null && inked > 0 && exposed > 0 && ((CombatMarkState) body).digicube$marks() == 0
                    && ((CombatMarkState) body).digicube$marks2() == 0;
            return outTicks = clear ? outTicks + 1 : 0;
        }

        private String burnVerdict(int fireTicks, Douse douse) {
            boolean pass = seen > 0 && emblem > 0 && vanillaFire == 0 && unlitBurn == 0;
            return (pass ? "PASS " : "FAIL ") + name + ": alight " + fireTicks + " ticks, " + douse.name().toLowerCase()
                    + "; Burn read on the client in " + seen + " of " + frames + " frames, its emblem in " + emblem
                    + "; frames with vanilla's fire and no Burn " + vanillaFire + ", with a Burn and no fire " + unlitBurn;
        }

        private String markVerdict() {
            boolean pass = inked > 0 && exposed > 0;
            return (pass ? "PASS " : "FAIL ") + name + ": Inked shown in " + inked + " and Exposed in " + exposed + " of "
                    + frames + " frames, both cleared on the client";
        }
    }
}
