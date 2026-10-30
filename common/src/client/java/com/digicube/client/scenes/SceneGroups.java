package com.digicube.client.scenes;

import java.util.ArrayList;
import java.util.List;

/**
 * Every group of scenes, in the order the run takes them; title scenes run before the world ones whatever their
 * place. A new group is a class whose scenes are added here, one line; the runner ({@link ClientScenes}) stays as it is.
 */
final class SceneGroups {

    private SceneGroups() {}

    static List<Scene> all() {
        List<Scene> scenes = new ArrayList<>();
        scenes.addAll(WorldBaseScenes.scenes());
        scenes.addAll(WorldScenes.scenes());
        scenes.addAll(ModeScenes.scenes());
        scenes.addAll(SpeciesStillScenes.scenes());
        scenes.addAll(TamerScenes.scenes());
        scenes.addAll(SpeciesMotionScenes.scenes());
        scenes.addAll(HudScenes.scenes());
        scenes.addAll(WheelScenes.scenes());
        scenes.addAll(AnalyzerScenes.scenes());
        scenes.addAll(DigispaceScenes.scenes());
        return scenes;
    }
}
