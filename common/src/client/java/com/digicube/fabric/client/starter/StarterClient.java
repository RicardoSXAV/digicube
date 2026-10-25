package com.digicube.fabric.client.starter;

import com.digicube.platform.ClientServices;
import com.digicube.starter.StarterChoicePayload;
import com.digicube.starter.StarterOfferPayload;
import com.digicube.starter.StarterResultPayload;
import net.minecraft.client.Minecraft;

/**
 * Client side of the first-partner prompt. An offer ({@link StarterSession}) waits until the world is actually on
 * screen: no other screen open, the player in a level and alive for a second. No loading
 * screen class is special-cased; the gate alone does it.
 */
public final class StarterClient extends StarterSession {
    /** Ticks the player must have spent in the world before the prompt opens. */
    private static final int SETTLE_TICKS = 20;

    /** Stores an offer received on the client thread. */
    public void offer(StarterOfferPayload payload) {
        pending = payload;
    }

    /** Delivers a server result to the currently open prompt. */
    public void receive(Minecraft client, StarterResultPayload payload) {
        if (client.gui.screen() instanceof StarterScreen screen) screen.receive(payload);
    }

    /** Forgets a pending offer on disconnect. */
    public void clear() {
        pending = null;
    }


    /** Opens a settled offer after the client tick. */
    public void tick(Minecraft client) {
        if (pending == null || client.gui.screen() != null || client.player == null || client.level == null
                || !client.player.isAlive() || client.player.tickCount < SETTLE_TICKS) return;
        StarterOfferPayload offer = pending;
        pending = null;
        client.gui.setScreen(new StarterScreen(this, offer));
    }

    @Override
    void send(StarterChoicePayload payload) {
        if (ClientServices.PLATFORM.canSendToServer(StarterChoicePayload.TYPE)) ClientServices.PLATFORM.sendToServer(payload);
    }
}
