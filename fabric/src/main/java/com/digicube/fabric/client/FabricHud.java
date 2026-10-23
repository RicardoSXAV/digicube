package com.digicube.fabric.client;

import com.digicube.client.HudPlacements;
import com.digicube.client.HudPlacements.Anchor;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.resources.Identifier;

import java.util.function.Function;

/** Places DigiCube's HUD elements with Fabric and records each placement in {@link HudPlacements}. */
public final class FabricHud {

    private FabricHud() {}

    /** Draws {@code element} right after the vanilla layer {@code anchor}. */
    public static void after(Anchor anchor, Identifier id, HudElement element) {
        HudElementRegistry.attachElementAfter(vanilla(anchor), id, element);
        HudPlacements.after(anchor, id);
    }

    /** Puts what {@code replacer} makes of the vanilla layer {@code anchor} in its place. */
    public static void replace(Anchor anchor, Function<HudElement, HudElement> replacer) {
        HudElementRegistry.replaceElement(vanilla(anchor), replacer);
        HudPlacements.replacing(anchor);
    }

    private static Identifier vanilla(Anchor anchor) {
        return switch (anchor) {
            case CROSSHAIR -> VanillaHudElements.CROSSHAIR;
            case HOTBAR -> VanillaHudElements.HOTBAR;
            case MISC_OVERLAYS -> VanillaHudElements.MISC_OVERLAYS;
            case MOUNT_HEALTH -> VanillaHudElements.MOUNT_HEALTH;
        };
    }
}
