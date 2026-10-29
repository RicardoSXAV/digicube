package com.digicube.client.scenes;

import com.digicube.Constants;
import com.mojang.blaze3d.platform.NativeImage;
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
        if (shown && Boolean.parseBoolean(System.getenv("DIGICUBE_SCENES_CAPTURE_BURST"))) {
            context.beforeScreenTick(minecraft -> {
                Constants.LOG.info("[client-scenario] capture burst begins: 3 immediate frames");
                for (int i = 0; i < 3; i++)
                    SceneFrame.capture(minecraft, SceneFrame.POINTER_X, SceneFrame.POINTER_Y, false, NativeImage::close);
                Constants.LOG.info("[client-scenario] capture burst completed: 3 immediate frames");
                return true;
            });
        }
    }
}
