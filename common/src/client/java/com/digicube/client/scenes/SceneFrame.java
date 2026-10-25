package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.mixin.GameRendererAccessor;
import com.digicube.mixin.MouseHandlerAccessor;
import com.digicube.mixin.UtilAccessor;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MusicToastDisplayState;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.PanoramaRenderState;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.util.TimeSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;

import java.util.function.Consumer;

/**
 * How every scene frame is made the same: the window held at one framebuffer size and GUI scale, the options that
 * shape a frame pinned, and each capture rendered by the runner itself, as {@code Minecraft.grabPanoramixScreenshot}
 * renders, with a fixed {@link DeltaTracker}, the pointer parked, the title panorama behind a screen with no world at
 * one turn and, for a scene that holds it, the game's clock at {@link #CLOCK_MILLIS}, then read back through
 * {@link Screenshot#takeScreenshot}.
 */
public final class SceneFrame {

    /** The framebuffer every scene is drawn in: the vanilla default window. */
    public static final int WIDTH = 854;
    public static final int HEIGHT = 480;
    /** The GUI scale vanilla picks for that window: 427 x 240 GUI pixels. */
    public static final int GUI_SCALE = 2;
    /** Where the pointer is parked unless a scene moves it: off the frame, over nothing. */
    public static final int POINTER_X = -100;
    public static final int POINTER_Y = -100;
    /** The view distance the scenes world is drawn at. */
    public static final int RENDER_DISTANCE = 8;
    /** The title panorama's turn behind a screen drawn with no world: where vanilla's starts. */
    public static final float PANORAMA_SPIN = 0.0F;
    /**
     * Where the game's clock ({@code Util.getMillis}) stands while a scene that holds it is drawn
     * ({@link SceneContext#holdClock}): a whole number of ten seconds, the start of whatever loops by the second.
     */
    public static final long CLOCK_MILLIS = 1_000_000L;

    private SceneFrame() {}

    /**
     * Holds the window at the capture size: the framebuffer and the GUI scale the game lays out and draws with, not
     * the window on the desktop, which keeps its size. An open screen is laid out again when the size changes.
     */
    static void hold(Minecraft minecraft) {
        Window window = minecraft.getWindow();
        if (window.getWidth() == WIDTH && window.getHeight() == HEIGHT && window.getGuiScale() == GUI_SCALE) return;
        window.setWidth(WIDTH);
        window.setHeight(HEIGHT);
        window.setGuiScale(GUI_SCALE);
        Screen screen = minecraft.gui.screen();
        if (screen != null) screen.resize(window.getGuiScaledWidth(), window.getGuiScaledHeight());
    }

    /**
     * Pins every option that changes a frame, in memory only (the options file is not written): the FANCY preset at
     * view distance 8, clouds, view bobbing, chat and the vignette off, the section fade-in off, a frozen enchantment
     * glint, no tutorial, autosave indicator, music toast or subtitles, en_us, first person, and no pause when the window
     * loses focus.
     *
     * @return whether the language changed, which reloads the resources
     */
    static boolean pinOptions(Minecraft minecraft) {
        Options options = minecraft.options;
        GraphicsPreset.FANCY.apply(minecraft);
        pin(options.renderDistance(), RENDER_DISTANCE);
        pin(options.cloudStatus(), CloudStatus.OFF);
        pin(options.chunkSectionFadeInTime(), 0.0);
        pin(options.bobView(), false);
        pin(options.chatVisibility(), ChatVisiblity.HIDDEN);
        pin(options.fov(), 70);
        pin(options.gamma(), 0.5);
        pin(options.fovEffectScale(), 1.0);
        pin(options.screenEffectScale(), 1.0);
        pin(options.darknessEffectScale(), 1.0);
        pin(options.damageTiltStrength(), 1.0);
        pin(options.glintSpeed(), 0.0);
        pin(options.glintStrength(), 0.75);
        pin(options.attackIndicator(), AttackIndicatorStatus.CROSSHAIR);
        pin(options.mainHand(), HumanoidArm.RIGHT);
        // the vignette darkens by 1 % of the way each tick from the join on, so its shade would count the ticks
        pin(options.vignette(), false);
        pin(options.textBackgroundOpacity(), 0.5);
        pin(options.backgroundForChatOnly(), true);
        pin(options.menuBackgroundBlurriness(), 5);
        pin(options.showAutosaveIndicator(), false);
        pin(options.musicToast(), MusicToastDisplayState.NEVER);
        pin(options.showSubtitles(), false);
        pin(options.hideLightningFlash(), false);
        pin(options.highContrast(), false);
        pin(options.forceUnicodeFont(), false);
        pin(options.japaneseGlyphVariants(), false);
        pin(options.inactivityFpsLimit(), InactivityFpsLimit.MINIMIZED);
        options.pauseOnLostFocus = false;
        options.tutorialStep = TutorialSteps.NONE;
        options.setCameraType(CameraType.FIRST_PERSON);
        minecraft.setLastInputType(InputType.NONE);
        if (minecraft.getLanguageManager().getSelected().equals("en_us")) return false;
        minecraft.getLanguageManager().setSelected("en_us");
        options.languageCode = "en_us";
        minecraft.reloadResourcePacks();
        return true;
    }

    private static <T> void pin(OptionInstance<T> option, T value) {
        option.set(value);
    }

    /**
     * Draws one frame at the held size with {@link DeltaTracker#ONE}, the block outline off, the pointer on the GUI
     * pixel ({@code pointerX}, {@code pointerY}) and, when {@code clockHeld}, the game's clock at {@link #CLOCK_MILLIS},
     * then asks for it back. The image reaches {@code taken} on the client thread a frame or more later, once the copy
     * is done; it is opaque and the receiver closes it.
     */
    static void capture(Minecraft minecraft, int pointerX, int pointerY, boolean clockHeld, Consumer<NativeImage> taken) {
        hold(minecraft);
        double x = minecraft.mouseHandler.xpos();
        double y = minecraft.mouseHandler.ypos();
        pointAt(minecraft, pointerX, pointerY);
        GameRenderer renderer = minecraft.gameRenderer;
        renderer.setRenderBlockOutline(false);
        try {
            if (clockHeld) atClock(() -> draw(renderer));
            else draw(renderer);
        } finally {
            renderer.setRenderBlockOutline(true);
            MouseHandlerAccessor pointer = (MouseHandlerAccessor) minecraft.mouseHandler;
            pointer.digicube$setXpos(x);
            pointer.digicube$setYpos(y);
        }
        Screenshot.takeScreenshot(renderer.mainRenderTarget(), taken);
    }

    private static void draw(GameRenderer renderer) {
        renderer.update(DeltaTracker.ONE);
        renderer.extract(DeltaTracker.ONE, true);
        // a screen with no world behind it draws the title panorama, which turns with real time from the game's start
        GuiRenderState gui = renderer.gameRenderState().guiRenderState;
        if (gui.panoramaRenderState != null) gui.panoramaRenderState = new PanoramaRenderState(PANORAMA_SPIN);
        if (Minecraft.getInstance().level == null || Minecraft.getInstance().player == null) {
            renderer.render(DeltaTracker.ONE, true);
            return;
        }
        // Vanilla adds its random block-light flicker to 1.4. Sample the neutral factor only for this draw.
        LightmapRenderState light = renderer.gameRenderState().lightmapRenderState;
        float blockFactor = light.blockFactor;
        boolean needsUpdate = light.needsUpdate;
        String probe = System.getenv("DIGICUBE_SCENES_BLOCK_FACTOR");
        float sampled = probe == null ? 1.4F : Float.parseFloat(probe);
        Constants.LOG.info("[scene-lightmap] live={} sample={} update={} sky={} brightness={}",
                blockFactor, sampled, needsUpdate, light.skyFactor, light.brightness);
        Constants.LOG.info("[scene-lightmap] blockTint={} skyColor={} ambient={} nightColor={} night={} dark={} boss={}",
                light.blockLightTint, light.skyLightColor, light.ambientColor, light.nightVisionColor,
                light.nightVisionEffectIntensity, light.darknessEffectScale, light.bossOverlayWorldDarkening);
        for (var entity : renderer.gameRenderState().levelRenderState.entityRenderStates) {
            if (entity.nameTag != null) Constants.LOG.info("[scene-lightmap] name={} light={}",
                    entity.nameTag.getString(), entity.lightCoords);
        }
        try {
            light.blockFactor = sampled;
            light.needsUpdate = true;
            renderer.render(DeltaTracker.ONE, true);
        } finally {
            light.blockFactor = blockFactor;
            // Restoring the fields alone leaves the sampled GPU texture active until a later light update.
            light.needsUpdate = true;
            try {
                ((GameRendererAccessor) renderer).digicube$lightmap().render(light);
            } finally {
                light.needsUpdate = needsUpdate;
            }
        }
    }

    /** Puts the pointer on the middle of the GUI pixel ({@code guiX}, {@code guiY}), so the scaled position truncates to it. */
    static void pointAt(Minecraft minecraft, int guiX, int guiY) {
        Window window = minecraft.getWindow();
        MouseHandlerAccessor pointer = (MouseHandlerAccessor) minecraft.mouseHandler;
        pointer.digicube$setXpos((guiX + 0.5) * window.getScreenWidth() / window.getGuiScaledWidth());
        pointer.digicube$setYpos((guiY + 0.5) * window.getScreenHeight() / window.getGuiScaledHeight());
    }

    /**
     * Runs {@code work} with the game's clock ({@code Util.getMillis}, {@code Util.getNanos}) standing at
     * {@link #CLOCK_MILLIS}, then gives the game its own clock back. Only drawing and focusing belong under it: the
     * game loop measures its ticks by this clock.
     */
    static void atClock(Runnable work) {
        TimeSource.NanoTimeSource clock = UtilAccessor.digicube$timeSource();
        Util.setTimeSource(TimeSource.constant(CLOCK_MILLIS * Util.NANOS_PER_MILLI));
        try {
            work.run();
        } finally {
            Util.setTimeSource(clock);
        }
    }
}
