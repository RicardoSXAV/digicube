package com.digicube.client.scenes;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What a scene's stage may do beyond the client ({@link Scene.Stage}), and what the runner waits for before the scene
 * settles: work queued on the integrated server's thread, ticks stepped in the frozen level, and waits on the client
 * (a screen the server opens, an item arriving in the hand). A capture may hold the clock, move the pointer, crop and
 * check the image, and run cleanup once it is written.
 */
public final class SceneContext {

    /** Client ticks with the client level no longer stepping before a step counts as over. */
    private static final int STEP_QUIET_TICKS = 3;

    private final Minecraft minecraft;
    private final List<CompletableFuture<?>> serverWork = new ArrayList<>();
    private final Deque<Predicate<Minecraft>> waits = new ArrayDeque<>();
    private final Deque<Predicate<Minecraft>> screenTickWaits = new ArrayDeque<>();
    private RuntimeException screenTickFailure;
    private int stepTicks;
    private int quietTicks;
    private boolean clockHeld;
    private float cameraYaw = SceneWorld.YAW;
    private float cameraPitch = SceneWorld.PITCH;
    private CompletableFuture<Boolean> serverStepping;
    private boolean serverStepped;
    private int pointerX = SceneFrame.POINTER_X;
    private int pointerY = SceneFrame.POINTER_Y;
    /** Framebuffer x, y, width and height of the part of the frame kept; null keeps all of it. */
    private int[] crop;
    private Runnable afterCapture = () -> {};
    private Consumer<Runnable> renderScope = Runnable::run;
    private Function<NativeImage, String> check = image -> null;
    private Predicate<NativeImage> redraw = image -> false;

    SceneContext(Minecraft minecraft) {
        this.minecraft = minecraft;
    }

    public Minecraft minecraft() {
        return minecraft;
    }

    /** Holds the world camera at a fixed heading for this scene, including the ticks that pick an aimed partner. */
    public void camera(float yaw, float pitch) {
        cameraYaw = yaw;
        cameraPitch = pitch;
        pinCamera();
    }

    void pinCamera() {
        SceneWorld.pinCamera(minecraft, cameraYaw, cameraPitch);
    }

    /**
     * Draws this scene's frame with the game's clock ({@code Util.getMillis}) standing at {@link SceneFrame#CLOCK_MILLIS},
     * so what a title screen times by the real clock (a text cursor's blink, a picture that changes every second) is
     * drawn at the same moment on every run. An integrated server also reads this global clock on its own thread;
     * world scenes must instead stage local tick counts without replacing that server's scheduling clock.
     */
    public void holdClock() {
        if (minecraft.getSingleplayerServer() != null)
            throw new IllegalStateException("a scene may hold the global clock only without an integrated server");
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

    /**
     * Waits and acts immediately before vanilla ticks the current screen. A newly opened screen can receive its first
     * input before its first tick, whichever end-of-tick hook opened it. These waits run in order, independently of
     * server-work waits; the scene settles only once both are done. A failure is reported by the runner at tick end.
     */
    public void beforeScreenTick(Predicate<Minecraft> done) {
        screenTickWaits.add(done);
    }

    void prepareScreenTick() {
        if (screenTickFailure != null) return;
        try {
            while (!screenTickWaits.isEmpty()) {
                if (!screenTickWaits.peek().test(minecraft)) return;
                screenTickWaits.poll();
            }
        } catch (RuntimeException failure) {
            screenTickFailure = failure;
        }
    }

    /** Parks the pointer on the GUI pixel ({@code guiX}, {@code guiY}) for this scene's capture. */
    public void pointer(int guiX, int guiY) {
        pointerX = guiX;
        pointerY = guiY;
    }

    /**
     * Keeps only the GUI rectangle at ({@code guiX}, {@code guiY}), {@code guiWidth} by {@code guiHeight}, of this
     * scene's frame: its framebuffer pixels are the image written and the pixels hashed.
     */
    public void crop(int guiX, int guiY, int guiWidth, int guiHeight) {
        int scale = SceneFrame.GUI_SCALE;
        if (guiX < 0 || guiY < 0 || guiWidth <= 0 || guiHeight <= 0
                || (guiX + guiWidth) * scale > SceneFrame.WIDTH || (guiY + guiHeight) * scale > SceneFrame.HEIGHT) {
            throw new IllegalArgumentException("crop " + guiX + "," + guiY + " " + guiWidth + "x" + guiHeight + " leaves the frame");
        }
        crop = new int[]{guiX * scale, guiY * scale, guiWidth * scale, guiHeight * scale};
    }

    /** Runs {@code work} on the client thread once this scene's image is written: closing what the stage opened, say. */
    public void afterCapture(Runnable work) {
        afterCapture = work;
    }

    /**
     * Wraps this scene's synchronous rendering in local presentation state. The wrapper must call {@code render}
     * once and restore every sampled field in {@code finally}; it must never replace a process-wide game clock.
     * Screenshot readback and {@link #afterCapture} happen later, outside this scope.
     */
    public void renderWith(Consumer<Runnable> scope) {
        renderScope = scope;
    }

    void render(Runnable capture) {
        renderScope.accept(capture);
    }

    /**
     * Fails the scene once its image is written when {@code check} finds a problem in it (the image kept, cropped if the
     * scene crops): the check returns what is wrong, or null.
     */
    public void check(Function<NativeImage, String> check) {
        this.check = check;
    }

    /** What the scene's check finds wrong with {@code image}, or null. */
    String problem(NativeImage image) {
        return check.apply(image);
    }

    /**
     * Draws the scene again, writing nothing yet, for as long as {@code redraw} answers true to the image it would keep:
     * it changes what the next one draws, a body's size say. The image it lets through is written and checked.
     */
    public void redrawWhile(Predicate<NativeImage> redraw) {
        this.redraw = redraw;
    }

    boolean redraws(NativeImage image) {
        return redraw.test(image);
    }

    int pointerX() {
        return pointerX;
    }

    int pointerY() {
        return pointerY;
    }

    /** The image this scene keeps of {@code frame}: the frame itself, or a new image of the crop that the caller closes. */
    NativeImage kept(NativeImage frame) {
        if (crop == null) return frame;
        NativeImage image = new NativeImage(crop[2], crop[3], false);
        frame.copyRect(image, crop[0], crop[1], 0, 0, crop[2], crop[3], false, false);
        return image;
    }

    void captured() {
        afterCapture.run();
    }

    /**
     * Whether everything the stage asked for is over: its server work has run (a failure there is thrown here), a step
     * has ended on the server and then left the client level quiet for a few ticks, and every wait has answered true.
     */
    boolean settled() {
        if (screenTickFailure != null) throw screenTickFailure;
        if (!screenTickWaits.isEmpty()) return false;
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
