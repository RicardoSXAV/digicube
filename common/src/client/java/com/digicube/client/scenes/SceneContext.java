package com.digicube.client.scenes;

import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What a scene's stage may do beyond the client ({@link Scene.Stage}), and what the runner waits for before the scene
 * settles: work queued on the integrated server's thread, ticks stepped in the frozen level, and waits on the client
 * (a screen the server opens, an item arriving in the hand). The pointer the capture parks can be moved for one scene.
 */
public final class SceneContext {

    /** Client ticks with the client level no longer stepping before a step counts as over. */
    private static final int STEP_QUIET_TICKS = 3;

    private final Minecraft minecraft;
    private final List<CompletableFuture<?>> serverWork = new ArrayList<>();
    private final Deque<Predicate<Minecraft>> waits = new ArrayDeque<>();
    private int stepTicks;
    private int quietTicks;
    private boolean clockHeld;
    private CompletableFuture<Boolean> serverStepping;
    private boolean serverStepped;
    private int pointerX = SceneFrame.POINTER_X;
    private int pointerY = SceneFrame.POINTER_Y;

    SceneContext(Minecraft minecraft) {
        this.minecraft = minecraft;
    }

    public Minecraft minecraft() {
        return minecraft;
    }

    /**
     * Draws this scene's frame with the game's clock ({@code Util.getMillis}) standing at {@link SceneFrame#CLOCK_MILLIS},
     * so what a screen times by the real clock (a text cursor's blink, a picture that changes every second) is drawn at
     * the same moment on every run.
     */
    public void holdClock() {
        clockHeld = true;
    }

    /**
     * {@link #holdClock()}, and runs {@code work} now with the clock standing there too: a text box focused under it
     * starts its cursor's blink at that moment, so the frame shows the cursor.
     */
    public void holdClock(Runnable work) {
        holdClock();
        SceneFrame.atClock(work);
    }

    boolean clockHeld() {
        return clockHeld;
    }

    /** Runs {@code work} on the integrated server's thread, in the order queued; the scene settles once it has run. */
    public void onServer(Consumer<MinecraftServer> work) {
        MinecraftServer server = server();
        serverWork.add(server.submit(() -> work.accept(server)));
    }

    /**
     * Runs the frozen level forward {@code ticks} ticks on both sides ({@code ServerTickRateManager.stepGameIfPaused}),
     * after the server work queued before it. Once per stage; the scene settles when the stepping is over.
     */
    public void step(int ticks) {
        if (ticks <= 0) throw new IllegalArgumentException("step at least one tick");
        if (stepTicks > 0) throw new IllegalStateException("a stage steps the level once");
        stepTicks = ticks;
        onServer(server -> {
            if (!server.tickRateManager().stepGameIfPaused(ticks)) throw new IllegalStateException("the level is not frozen");
        });
    }

    /**
     * Waits until {@code done} answers true, after the server work and any step: it is asked once a client tick, at the
     * tick's end, and the waits run in the order queued, so one may also act (a key, a click, an item used) the moment
     * what it waits for is there. The scene settles once every wait is over; a wait that throws fails the scene.
     */
    public void until(Predicate<Minecraft> done) {
        waits.add(done);
    }

    /** Parks the pointer on the GUI pixel ({@code guiX}, {@code guiY}) for this scene's capture. */
    public void pointer(int guiX, int guiY) {
        pointerX = guiX;
        pointerY = guiY;
    }

    int pointerX() {
        return pointerX;
    }

    int pointerY() {
        return pointerY;
    }

    /**
     * Whether everything the stage asked for is over: its server work has run (a failure there is thrown here), a step
     * has ended on the server and then left the client level quiet for a few ticks, and every wait has answered true.
     */
    boolean settled() {
        for (CompletableFuture<?> work : serverWork) {
            if (!work.isDone()) return false;
            work.join();
        }
        if (stepTicks > 0 && !stepped()) return false;
        while (!waits.isEmpty()) {
            if (!waits.peek().test(minecraft)) return false;
            waits.poll();
        }
        return true;
    }

    /** The step has ended on the server and the client level has been quiet for a few ticks since. */
    private boolean stepped() {
        if (!serverStepped) {
            if (serverStepping == null) {
                MinecraftServer server = server();
                serverStepping = server.submit(() -> server.tickRateManager().isSteppingForward());
            }
            if (!serverStepping.isDone()) return false;
            serverStepped = !serverStepping.join();
            serverStepping = null;
            return false;
        }
        boolean clientStepping = minecraft.level != null && minecraft.level.tickRateManager().isSteppingForward();
        quietTicks = clientStepping ? 0 : quietTicks + 1;
        return quietTicks >= STEP_QUIET_TICKS;
    }

    private MinecraftServer server() {
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null) throw new IllegalStateException("no integrated server: server work belongs to world scenes");
        return server;
    }
}
