package com.digicube.neoforge.client.bind;

import com.digicube.fabric.client.mode.ModeSection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Fabric API {@code client.screen.v1} on NeoForge: the DigiCube Mode section's hooks on Create World.
 *
 * <p>Fabric's {@code ScreenEvents.AFTER_INIT} runs at the end of {@code Screen.init(int, int)} and of
 * {@code Screen.resize}, on every call. NeoForge's {@code ScreenEvent.Init.Post} comes only on a screen's first
 * initialisation and on {@code rebuildWidgets}, never on a resize, and before the screen repositions its elements;
 * NeoForge has no screen tick event at all. So {@code com.digicube.neoforge.mixin.client.MixinScreenInit} calls
 * {@link #afterInit} from Fabric's two points, and {@code com.digicube.neoforge.mixin.client.MixinGuiScreenTick} calls
 * {@link #afterTick} right after {@code Gui.tick} ticks the open screen, with the screen it ticked, as Fabric's
 * {@code afterTick} does. Drawing is {@code ScreenEvent.Render.Post}, posted right after the screen extracts its render
 * state, where Fabric's {@code afterExtract} runs; NeoForge also posts it for the screens of its background layers,
 * which Fabric does not draw, so only the open screen is drawn on. Keys are {@code ScreenEvent.KeyPressed.Pre}, posted
 * after {@code Screen.afterKeyboardAction} and right before {@code Screen.keyPressed}, where Fabric asks
 * {@code allowKeyPress}: cancelling it skips {@code keyPressed} and counts the key as handled, as Fabric's {@code false}
 * does.
 *
 * <p>Fabric registers the tick, draw and key listeners on each Create World screen when it is initialised, after
 * clearing the ones of its previous initialisation, so each fires once per tick, frame or key for an initialised
 * screen. Here they are registered once, on the game bus, and pick Create World screens out; every screen that ticks,
 * draws or takes keys has been initialised by {@code Gui.setScreen} first.
 */
public final class ClientScreenBinding {

    private ClientScreenBinding() {}

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, ClientScreenBinding::afterExtract);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.KeyPressed.Pre.class, ClientScreenBinding::allowKeyPress);
    }

    /** The end of {@code Screen.init(int, int)} or {@code Screen.resize}: Fabric's {@code AFTER_INIT}. */
    public static void afterInit(Screen screen) {
        if (screen instanceof CreateWorldScreen create) ModeSection.tick(create);
    }

    /** The open screen has just ticked: Fabric's {@code afterTick}. */
    public static void afterTick(Screen screen) {
        if (screen instanceof CreateWorldScreen create) ModeSection.tick(create);
    }

    private static void afterExtract(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof CreateWorldScreen create && create == Minecraft.getInstance().gui.screen())
            ModeSection.draw(create, event.getGuiGraphics());
    }

    private static void allowKeyPress(ScreenEvent.KeyPressed.Pre event) {
        if (event.getScreen() instanceof CreateWorldScreen create && !ModeSection.allowKey(create, event.getKeyEvent()))
            event.setCanceled(true);
    }
}
