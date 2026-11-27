package com.digicube.fabric.client.digivice;

import com.digicube.client.scenes.ClientScenes;

import java.util.UUID;

/** Development scene access to cosmetic island state; no world member, screen selection or action is changed here. */
public final class DigispacePresentation {
    private DigispacePresentation() {}

    /** A read-only camera sample for checking the result of ordinary scene input. */
    public record Camera(int zoom, double centerX, double centerY) {}

    public static Camera camera(DigiviceScreen screen) {
        ClientScenes.requirePresentationThread();
        return screen.sceneCamera();
    }

    /** Replaces the persistent herd until the returned restoration is called from the scene's cleanup finally. */
    public static Runnable isolateHerd() {
        ClientScenes.requirePresentationThread();
        Runnable restore = DigispaceTab.isolateSceneHerd();
        return () -> {
            ClientScenes.requirePresentationThread();
            restore.run();
        };
    }

    /** The actual screen clock; input can be scheduled before a specified tick without changing that clock. */
    public static int age(DigiviceScreen screen) {
        ClientScenes.requirePresentationThread();
        return screen.ticks();
    }

    /** A copy of a walker's position, used only to aim vanilla input at its visible sprite. */
    public static double[] position(UUID id) {
        ClientScenes.requirePresentationThread();
        return DigispaceTab.scenePosition(id);
    }
}
