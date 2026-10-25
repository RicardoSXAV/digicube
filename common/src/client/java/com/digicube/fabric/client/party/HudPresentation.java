package com.digicube.fabric.client.party;

import com.digicube.client.scenes.ClientScenes;

import java.util.UUID;

/** Local HUD presentation sampling for development scenes; the normal input, payload and draw paths stay in use. */
public final class HudPresentation {
    private HudPresentation() {}

    /** Saves the selection, local ages, pending order and readout memory before a group installs protocol fixtures. */
    public static Runnable remember(PartySession session) {
        ClientScenes.requirePresentationThread();
        int selected = session.selected, age = session.snapshotAge;
        UUID ordered = session.ordered;
        var aimed = PartySession.aimed;
        var sighted = session.sighted;
        Runnable hud = session.hud.rememberPresentation();
        return () -> {
            ClientScenes.requirePresentationThread();
            session.selected = selected;
            session.snapshotAge = age;
            session.ordered = ordered;
            PartySession.aimed = aimed;
            session.sighted = sighted;
            hud.run();
        };
    }

    public static int selected(PartySession session) {
        ClientScenes.requirePresentationThread();
        return session.selected;
    }

    public static String notice(PartySession session, UUID member) {
        ClientScenes.requirePresentationThread();
        return session.notice(member);
    }

    /** Samples only local countdowns and card animation, restoring them even when frame extraction fails. */
    public static void atAge(PartySession session, int age, Runnable render) {
        ClientScenes.requirePresentationThread();
        if (age < 1) throw new IllegalArgumentException("sample at least one HUD tick");
        int previous = session.snapshotAge;
        try {
            session.snapshotAge = age;
            session.hud.samplePresentation(session.snapshot, age, render);
        } finally {
            session.snapshotAge = previous;
        }
    }
}
