package com.digicube.client.scenes;

import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.fabric.client.gui.DigiTheme;
import com.digicube.fabric.client.gui.DigimonPreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Group {@code species}: every species the registry holds, drawn through {@link DigimonPreview} as a screen draws it,
 * from the front, three-quarter, side and back at two ticks of its idle, on a flat backdrop, each image cropped to the
 * viewport: {@code species/<id>_<view>_<tick>.png}. A species added as data adds its images.
 *
 * <p>Each image has a preview of its own, made fresh and drawn at partial tick 0 on every frame, with an entity id of
 * its own taken from its name ({@link #previewId}). The renderer keeps a body's cloth, ropes and tails by entity, and
 * entities are equal by id, so a shared id would hand an image the chain state of an earlier one until that one's
 * entity is collected; with its own id each image's chains start anew and move only as the clock moves, which it does
 * not. The id also seeds the mouth, the same on every run whatever previews other screens made before.
 */
final class SpeciesStillScenes {

    private static final String GROUP = "species";
    /** The idle's ticks drawn: its first, and a second in, short of the shortest idle loop (40 ticks). */
    private static final int[] TICKS = {0, 20};
    private static final int SETTLE_TICKS = 1;
    /** Preview ids lie in [ID_BASE - ID_SPREAD + 1, ID_BASE]: far below the screens' run from -1000 and every level entity. */
    private static final int ID_BASE = -(1 << 24);
    private static final int ID_SPREAD = 1 << 25;
    /** The viewport, a square of GUI pixels in the middle of the frame, and the row the feet stand on. */
    private static final int VIEWPORT = 200;
    private static final int X = (SceneFrame.WIDTH / SceneFrame.GUI_SCALE - VIEWPORT) / 2;
    private static final int Y = (SceneFrame.HEIGHT / SceneFrame.GUI_SCALE - VIEWPORT) / 2;
    private static final int FOOT_Y = Y + Math.round(VIEWPORT * DigiTheme.PREVIEW_FOOT_LINE);
    /** The flat backdrop: a neutral grey, under light and dark bodies alike. */
    private static final int BACKDROP = 0xFF808080;

    /** The sides a body is seen from: the preview's turntable angle, 0 facing the camera. */
    private enum View {
        FRONT("front", 0.0F), THREE_QUARTER("three_quarter", 45.0F), SIDE("side", 90.0F), BACK("back", 180.0F);

        private final String id;
        private final float yaw;

        View(String id, float yaw) {
            this.id = id;
            this.yaw = yaw;
        }
    }

    private SpeciesStillScenes() {}

    static List<Scene> scenes() {
        List<Identifier> species = DigimonSpeciesRegistry.all().stream().map(DigimonSpecies::id).sorted().toList();
        int count = species.size() * View.values().length * TICKS.length;
        List<Scene> scenes = new ArrayList<>();
        Map<Integer, String> ids = new HashMap<>();
        for (Identifier id : species) {
            for (View view : View.values()) {
                for (int tick : TICKS) {
                    String name = id.getPath() + "_" + view.id + "_" + tick;
                    int previewId = previewId(name);
                    String other = ids.put(previewId, name);
                    if (other != null) throw new IllegalStateException(other + " and " + name + " share preview id " + previewId);
                    boolean last = scenes.size() == count - 1;
                    scenes.add(Scene.world(GROUP, name, SETTLE_TICKS, context -> stage(context, id, previewId, view.yaw, tick, last)));
                }
            }
        }
        return scenes;
    }

    /** The entity id of the image {@code name}'s preview: from the name alone, so adding a species moves no other's. */
    static int previewId(String name) {
        return ID_BASE - Math.floorMod(name.hashCode(), ID_SPREAD);
    }

    /** Opens the screen on a fresh preview at {@code tick}; after the group's last image it closes, leaving the bare world. */
    private static void stage(SceneContext context, Identifier species, int previewId, float yaw, int tick, boolean last) {
        Minecraft minecraft = context.minecraft();
        DigimonPreview preview = DigimonPreview.create(minecraft, species, previewId);
        if (preview == null) throw new IllegalStateException("no preview of " + species);
        for (int i = 0; i < tick; i++) preview.tick();
        minecraft.gui.setScreen(new StillScreen(preview, yaw));
        context.crop(X, Y, VIEWPORT, VIEWPORT);
        if (last) context.afterCapture(() -> minecraft.gui.setScreen(null));
    }

    /** The backdrop over the whole frame and the one preview in the viewport; it never ticks the preview. */
    private static final class StillScreen extends Screen {

        private final DigimonPreview preview;
        private final float yaw;

        StillScreen(DigimonPreview preview, float yaw) {
            super(Component.empty());
            this.preview = preview;
            this.yaw = yaw;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(0, 0, width, height, BACKDROP);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            preview.draw(graphics, X, Y, X + VIEWPORT, Y + VIEWPORT, FOOT_Y, yaw, 0.0F, 0.0F, 0.0F);
        }
    }
}
