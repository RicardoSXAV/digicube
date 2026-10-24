package com.digicube.client.scenes;

import net.minecraft.client.gui.Hud;

import java.util.List;

/**
 * Group {@code world_base}: the empty scenes world from the fixed camera, vanilla only, with the HUD hidden and then
 * shown (hotbar, hearts, food, experience, the crosshair and the bare hand). It proves the runner and is the backdrop
 * every world group draws on.
 */
final class WorldBaseScenes {

    private static final String GROUP = "world_base";
    private static final int SETTLE_TICKS = 5;

    private WorldBaseScenes() {}

    static List<Scene> scenes() {
        return List.of(
                Scene.world(GROUP, "hud_hidden", SETTLE_TICKS, context -> hud(context, false)),
                Scene.world(GROUP, "hud_shown", SETTLE_TICKS, context -> hud(context, true)));
    }

    private static void hud(SceneContext context, boolean shown) {
        Hud hud = context.minecraft().gui.hud;
        if (hud.isHidden() == shown) hud.toggle();
    }
}
