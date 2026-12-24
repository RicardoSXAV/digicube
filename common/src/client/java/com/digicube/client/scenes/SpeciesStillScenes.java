package com.digicube.client.scenes;

import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.fabric.client.gui.DigimonPreview;
import com.mojang.blaze3d.platform.NativeImage;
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
 * viewport: {@code species/<id>_<view>_<tick>.png}. A species added as data adds its images. The preview scales a body
 * by its hitbox; one that reaches past the viewport all the same (wide wings, a hanging tail) is drawn smaller, nearer
 * the middle, until all of it shows, and a body that still reaches the viewport's edge fails its scene.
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
    /**
     * The viewport in GUI pixels, centred in the frame, and the share of its height above the row the feet stand on. The
     * preview scales a body from the viewport's height alone, so the width only makes room for long bodies; the feet
     * stand low so tall wings and horns fit above them.
     */
    private static final int VIEW_WIDTH = 420;
    private static final int VIEW_HEIGHT = 200;
    private static final float FOOT_LINE = 0.92F;
    private static final int X = (SceneFrame.WIDTH / SceneFrame.GUI_SCALE - VIEW_WIDTH) / 2;
    private static final int Y = (SceneFrame.HEIGHT / SceneFrame.GUI_SCALE - VIEW_HEIGHT) / 2;
    private static final int FOOT_Y = Y + Math.round(VIEW_HEIGHT * FOOT_LINE);
    /** The feet's row of a body drawn smaller to fit, which may hang below its feet as well. */
    private static final int FITTED_FOOT_Y = Y + Math.round(VIEW_HEIGHT * 0.6F);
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
                    scenes.add(Scene.world(GROUP, name, SETTLE_TICKS, context -> stage(context, name, id, previewId, view.yaw, tick, last)));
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
    private static void stage(SceneContext context, String name, Identifier species, int previewId, float yaw, int tick, boolean last) {
        Minecraft minecraft = context.minecraft();
        DigimonPreview preview = DigimonPreview.create(minecraft, species, previewId);
        if (preview == null) throw new IllegalStateException("no preview of " + species);
        for (int i = 0; i < tick; i++) preview.tick();
        FittedSize size = new FittedSize(1.0F);
        minecraft.gui.setScreen(new StillScreen(preview, yaw, size));
        context.crop(X, Y, VIEW_WIDTH, VIEW_HEIGHT);
        size.fit(context, GROUP + "/" + name, image -> edge(image) != null);
        context.check(SpeciesStillScenes::edge);
        if (last) context.afterCapture(() -> minecraft.gui.setScreen(null));
    }

    /** Where the body reaches the image's edge, or null when the edge is all backdrop. */
    private static String edge(NativeImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        for (int x = 0; x < width; x++) {
            if (image.getPixel(x, 0) != BACKDROP) return "the body reaches the viewport's top edge at x " + x;
            if (image.getPixel(x, height - 1) != BACKDROP) return "the body reaches the viewport's bottom edge at x " + x;
        }
        for (int y = 0; y < height; y++) {
            if (image.getPixel(0, y) != BACKDROP) return "the body reaches the viewport's left edge at y " + y;
            if (image.getPixel(width - 1, y) != BACKDROP) return "the body reaches the viewport's right edge at y " + y;
        }
        return null;
    }

    /** The backdrop over the whole frame and the one preview in the viewport; it never ticks the preview. */
    private static final class StillScreen extends Screen {

        private final DigimonPreview preview;
        private final float yaw;
        private final FittedSize size;

        StillScreen(DigimonPreview preview, float yaw, FittedSize size) {
            super(Component.empty());
            this.preview = preview;
            this.yaw = yaw;
            this.size = size;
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
            preview.draw(graphics, X, Y, X + VIEW_WIDTH, Y + VIEW_HEIGHT, size.smaller() ? FITTED_FOOT_Y : FOOT_Y, yaw,
                    0.0F, 0.0F, 0.0F, size.get());
        }
    }
}
