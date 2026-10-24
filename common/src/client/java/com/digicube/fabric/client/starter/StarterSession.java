package com.digicube.fabric.client.starter;

import com.digicube.starter.StarterChoicePayload;
import com.digicube.starter.StarterOfferPayload;

/**
 * The first-partner offer as this client holds it, which the prompt puts back or clears: the loader's client keeps the
 * offer the server sent until the world is on screen, opens the prompt on it, and sends the choice.
 */
public abstract class StarterSession {
    StarterOfferPayload pending;

    /** The screen went away without an answer (death, another screen): show it again later. */
    void repend(StarterOfferPayload offer) {
        pending = offer;
    }

    void clearPending() {
        pending = null;
    }

    /** Sends the tamer's answer to the server, when it takes one. */
    abstract void send(StarterChoicePayload payload);
}
