package com.digicube.fabric.client.render;

import com.digicube.Constants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Fabric subscriptions for shared body effects and combat mark drawing. */
public final class FabricBodyVisuals {
    private FabricBodyVisuals() {}

    public static void initInked() {
        InkedVisuals.prepare();
        ClientTickEvents.END_CLIENT_TICK.register(InkedVisuals::tick);
        com.digicube.fabric.client.FabricHud.after(com.digicube.client.HudPlacements.Anchor.MISC_OVERLAYS, Constants.id("inked_view"), (graphics, delta) -> InkedVisuals.screen(graphics, delta));
    }

    public static void initBurned() {
        if (BodyLightTerrain.available()) {
            LevelExtractionEvents.END_EXTRACTION.register(context -> BodyLights.get().extract(
                    context.level(), context.levelState(), context.deltaTracker().getGameTimeDeltaPartialTick(false)));
            LevelRenderEvents.START_MAIN.register(context -> BodyLights.get().beginFrame());
            LevelRenderEvents.END_MAIN.register(context -> BodyLights.get().endFrame());
            ClientLifecycleEvents.CLIENT_STOPPING.register(client -> BodyLights.get().close());
        }
        ClientTickEvents.END_CLIENT_TICK.register(BodyLights::tick);
        BurnedVisuals.prepare();
        ClientTickEvents.END_CLIENT_TICK.register(BurnedVisuals::tick);
        com.digicube.fabric.client.FabricHud.after(com.digicube.client.HudPlacements.Anchor.MISC_OVERLAYS, Constants.id("burned_view"), BurnedVisuals::screen);
    }

    public static void initShocked() {
        ShockedBodies.prepare();
        ClientTickEvents.END_CLIENT_TICK.register(ShockedBodies::tick);
    }

    public static void initMarks() {
        CombatMarkBadges.prepare();
        IdleSprites.prepare();
        LevelExtractionEvents.END_EXTRACTION.register(context -> CombatMarkBadges.extractRows(context.levelState()));
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> CombatMarkBadges.submit(context.levelState(), context.poseStack(), context.submitNodeCollector()));
    }
}
