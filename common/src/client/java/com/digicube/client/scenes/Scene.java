package com.digicube.client.scenes;

import java.util.regex.Pattern;

/**
 * One image of the scenes run ({@link ClientScenes}): its stage runs once, the client then ticks
 * {@code settleTicks} times, and the frame is captured as {@code digicube_scenes/<group>/<name>.png}. A title scene
 * runs before the scenes world exists, from the title screen; a world scene runs in that world with its level frozen
 * ({@link SceneWorld}).
 *
 * @param group       the folder, one per group of scenes ({@link SceneGroups})
 * @param name        the file name, unique in its group
 * @param inWorld     whether the scene runs in the scenes world rather than before it
 * @param settleTicks client ticks between the end of the stage and the capture
 * @param stage       what the scene sets up: a screen, a body, the HUD
 */
public record Scene(String group, String name, boolean inWorld, int settleTicks, Stage stage) {

    private static final Pattern NAME = Pattern.compile("[a-z0-9_]+");

    public Scene {
        if (!NAME.matcher(group).matches() || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("scene names are lowercase letters, digits and _: " + group + "/" + name);
        }
        if (settleTicks < 0) throw new IllegalArgumentException("negative settle for " + group + "/" + name);
    }

    /** A scene before the world: screens reached from the title screen. */
    public static Scene title(String group, String name, int settleTicks, Stage stage) {
        return new Scene(group, name, false, settleTicks, stage);
    }

    /** A scene in the frozen scenes world, seen from the fixed camera ({@link SceneWorld}). */
    public static Scene world(String group, String name, int settleTicks, Stage stage) {
        return new Scene(group, name, true, settleTicks, stage);
    }

    /** {@code <group>/<name>}, as the log and the image's path name it. */
    public String id() {
        return group + "/" + name;
    }

    /** What a scene does before it settles. It runs on the client thread, once. */
    @FunctionalInterface
    public interface Stage {
        void stage(SceneContext context);
    }
}
