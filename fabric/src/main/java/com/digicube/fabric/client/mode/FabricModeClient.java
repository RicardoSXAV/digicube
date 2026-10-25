package com.digicube.fabric.client.mode;

import com.digicube.platform.Services;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

/** Fabric subscriptions for the shared mode section and development screenshots. */
public final class FabricModeClient {
    private FabricModeClient() {}

    /** Wires the guards and cards on every Create World screen initialization. */
    public static void initSection() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof CreateWorldScreen create)) return;
            ScreenEvents.afterTick(create).register(s -> ModeSection.tick(create));
            ScreenEvents.afterExtract(create).register((s, graphics, mouseX, mouseY, partial) -> ModeSection.draw(create, graphics));
            ScreenKeyboardEvents.allowKeyPress(create).register((s, key) -> ModeSection.allowKey(create, key));
            ModeSection.tick(create);
        });
    }

    /** Registers the screenshot clock only for an explicitly enabled development run. */
    public static void initShots() {
        if (!"1".equals(System.getenv("DIGICUBE_MODE_SHOTS")) || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        ModeScreenShots shots = new ModeScreenShots();
        ClientTickEvents.END_CLIENT_TICK.register(shots::tick);
    }
}
