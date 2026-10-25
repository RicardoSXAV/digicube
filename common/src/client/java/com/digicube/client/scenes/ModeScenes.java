package com.digicube.client.scenes;

import com.digicube.fabric.client.mode.WorldListMode;
import com.digicube.mode.DigiCubeMode;
import com.digicube.mode.DigiCubeModeData;
import com.digicube.platform.Services;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelSummary;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Group {@code mode}, before the world: Create World's DigiCube Mode section in each state it shows, and the world
 * list's mode badges. The screens are reached as a player reaches them: {@code CreateWorldScreen.openFresh} and
 * {@link SelectWorldScreen}, focus moved among the screen's children, and clicks, keys and text through the window
 * ({@link SceneInput}). Every frame holds the clock ({@link SceneContext#holdClock}): the cards' pictures change by the
 * second and the text boxes blink.
 *
 * <p>The list shows three worlds this group writes on each run, and no other world of the run's folder (the search
 * box keeps those whose folder names hold {@link #FILTER}): one in CLASSIC, one in TAMER and one from before modes,
 * each with its own fixed last-played time, so the order and dates are the same on every run.
 */
final class ModeScenes {

    private static final String GROUP = "mode";
    /** Client ticks from a stage to its capture. */
    private static final int SETTLE_TICKS = 2;
    /** After a refused Enter: the buttons' flash is on for its first three ticks, so the capture is in the middle. */
    private static final int REFUSED_SETTLE_TICKS = 1;
    /** The info key's name, which finds it among the screen's children. */
    private static final String INFO_KEY = "gui.digicube.mode.info";
    /** What the world list's search box is given: in the folder name of each world this group writes, and no other's. */
    private static final String FILTER = "digicube_scenes_mode";
    /** The worlds the list shows, in the order it shows them: the most recently played first. */
    private static final List<ListedWorld> WORLDS = List.of(
            new ListedWorld(FILTER + "_classic", "Classic World", DigiCubeMode.CLASSIC, Instant.parse("2026-10-03T12:00:00Z")),
            new ListedWorld(FILTER + "_tamer", "Tamer World", DigiCubeMode.TAMER, Instant.parse("2026-10-02T12:00:00Z")),
            new ListedWorld(FILTER + "_unset", "World Before Modes", DigiCubeMode.UNSET, Instant.parse("2026-10-01T12:00:00Z")));

    private ModeScenes() {}

    static List<Scene> scenes() {
        return List.of(
                Scene.title(GROUP, "unset", SETTLE_TICKS, ModeScenes::unset),
                Scene.title(GROUP, "cards", SETTLE_TICKS, ModeScenes::cards),
                Scene.title(GROUP, "cards_classic", SETTLE_TICKS, ModeScenes::cardsClassic),
                Scene.title(GROUP, "classic", SETTLE_TICKS, ModeScenes::classic),
                Scene.title(GROUP, "enter_refused", REFUSED_SETTLE_TICKS, ModeScenes::enterRefused),
                Scene.title(GROUP, "world_list", SETTLE_TICKS, ModeScenes::worldList));
    }

    /** A fresh Create World: no mode picked, Create New World inactive, the name box focused. */
    private static void unset(SceneContext context) {
        CreateWorldScreen screen = openCreateWorld(context.minecraft());
        EditBox name = child(screen, EditBox.class);
        context.holdClock(() -> focusAnew(screen, name));
    }

    /** The info key focused from the keyboard: both cards up, neither picked. */
    private static void cards(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        CreateWorldScreen screen = createWorld(minecraft);
        context.holdClock(() -> focusFromKeyboard(minecraft, screen, widget(screen, INFO_KEY)));
    }

    /** Classic clicked, then the info key focused from the keyboard again: the cards up, Classic's turned amber. */
    private static void cardsClassic(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        CreateWorldScreen screen = createWorld(minecraft);
        SceneInput.click(minecraft, widget(screen, DigiCubeMode.CLASSIC.translationKey()));
        DigiCubeMode picked = screen.getUiState().getGameRules().get(Services.PLATFORM.modeRule());
        if (picked != DigiCubeMode.CLASSIC) throw new IllegalStateException("a click on Classic picked " + picked);
        context.holdClock(() -> focusFromKeyboard(minecraft, screen, widget(screen, INFO_KEY)));
    }

    /** The pointer's input again and nothing focused: Classic picked, the cards down. */
    private static void classic(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        CreateWorldScreen screen = createWorld(minecraft);
        minecraft.setLastInputType(InputType.MOUSE);
        context.holdClock(() -> screen.setFocused(null));
    }

    /**
     * A fresh Create World and Enter pressed in the name box with no mode picked: refused, the focus on Classic and both
     * buttons flashing yellow. Had Enter not been refused, it would have created the world.
     */
    private static void enterRefused(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        CreateWorldScreen screen = openCreateWorld(minecraft);
        minecraft.setLastInputType(InputType.MOUSE);
        EditBox name = child(screen, EditBox.class);
        context.holdClock(() -> focusAnew(screen, name));
        SceneInput.key(minecraft, GLFW.GLFW_KEY_ENTER);
        if (minecraft.gui.screen() != screen) throw new IllegalStateException("Enter with no mode picked left Create World");
        if (screen.getFocused() != widget(screen, DigiCubeMode.CLASSIC.translationKey())) {
            throw new IllegalStateException("Enter with no mode picked did not move the focus to Classic");
        }
    }

    /** The world list with this group's worlds only: Classic's and Tamer's badges before their lines, vanilla's line for the third. */
    private static void worldList(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        for (ListedWorld world : WORLDS) write(minecraft, world);
        minecraft.setLastInputType(InputType.NONE);
        SelectWorldScreen screen = new SelectWorldScreen(new TitleScreen());
        minecraft.gui.setScreen(screen);
        SceneInput.type(minecraft, FILTER);
        EditBox search = child(screen, EditBox.class);
        if (!search.getValue().equals(FILTER)) throw new IllegalStateException("the search box holds '" + search.getValue() + "'");
        context.holdClock(() -> focusAnew(screen, search));
        context.until(m -> listed(screen));
    }

    // ---------- Create World ----------

    private static CreateWorldScreen openCreateWorld(Minecraft minecraft) {
        CreateWorldScreen.openFresh(minecraft, () -> minecraft.gui.setScreen(new TitleScreen()));
        CreateWorldScreen screen = createWorld(minecraft);
        widget(screen, DigiCubeMode.CLASSIC.translationKey());
        return screen;
    }

    /** The Create World screen the group's first stage opened, still up. */
    private static CreateWorldScreen createWorld(Minecraft minecraft) {
        if (minecraft.gui.screen() instanceof CreateWorldScreen screen) return screen;
        Screen shown = minecraft.gui.screen();
        throw new IllegalStateException("Create World is not up: " + (shown == null ? "no screen" : shown.getClass().getSimpleName()));
    }

    private static void focusFromKeyboard(Minecraft minecraft, Screen screen, GuiEventListener child) {
        minecraft.setLastInputType(InputType.KEYBOARD_TAB);
        screen.setFocused(child);
    }

    /** Focuses {@code box} again, so its cursor's blink starts now: under the held clock, the frame shows the cursor. */
    private static void focusAnew(Screen screen, EditBox box) {
        screen.setFocused(null);
        screen.setFocused(box);
    }

    /** The screen's child named by the translation key {@code key}: the section's info key or one of its buttons. */
    private static AbstractWidget widget(Screen screen, String key) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.getMessage().getContents() instanceof TranslatableContents text
                    && text.getKey().equals(key)) {
                return widget;
            }
        }
        throw new IllegalStateException("no " + key + " on " + screen.getClass().getSimpleName() + ": is the DigiCube Mode section there?");
    }

    private static <T> T child(Screen screen, Class<T> type) {
        for (GuiEventListener child : screen.children()) if (type.isInstance(child)) return type.cast(child);
        throw new IllegalStateException("no " + type.getSimpleName() + " on " + screen.getClass().getSimpleName());
    }

    // ---------- the world list ----------

    /**
     * Writes {@code world} anew, as its server leaves it on disk: {@code level.dat} from vanilla's level data with the
     * fixed last-played time, and for a world in a mode the mode's saved data, which the list reads. The level data's
     * {@code SpecialWorldProperty} is deprecated in 26.2, yet Create World still builds every new world's data with it.
     */
    @SuppressWarnings("deprecation")
    private static void write(Minecraft minecraft, ListedWorld world) {
        LevelStorageSource levels = minecraft.getLevelSource();
        try {
            if (levels.levelExists(world.id())) {
                try (LevelStorageSource.LevelStorageAccess access = levels.createAccess(world.id())) {
                    access.deleteLevel();
                }
            }
            try (LevelStorageSource.LevelStorageAccess access = levels.createAccess(world.id())) {
                LevelSettings settings = new LevelSettings(world.name(), GameType.SURVIVAL, LevelSettings.DifficultySettings.DEFAULT,
                        false, WorldDataConfiguration.DEFAULT);
                CompoundTag data = new PrimaryLevelData(settings, PrimaryLevelData.SpecialWorldProperty.NONE, Lifecycle.stable())
                        .createTag(null);
                data.putLong("LastPlayed", world.lastPlayed().toEpochMilli());
                access.saveLevelData(new Dynamic<>(NbtOps.INSTANCE, data));
            }
            if (world.mode().chosen()) writeMode(levels.getLevelPath(world.id()), world.mode());
        } catch (IOException failure) {
            throw new UncheckedIOException("could not write the world " + world.id(), failure);
        }
        DigiCubeMode read = DigiCubeModeData.read(levels.getLevelPath(world.id()));
        if (read != world.mode()) throw new IllegalStateException(world.id() + " reads as " + read + ", not " + world.mode());
    }

    /** The mode's saved data as the world's server saves it: the mode under {@code data}, the data version beside it. */
    private static void writeMode(Path world, DigiCubeMode mode) throws IOException {
        CompoundTag data = new CompoundTag();
        data.put("mode", DigiCubeMode.CODEC.encodeStart(NbtOps.INSTANCE, mode).getOrThrow());
        CompoundTag file = new CompoundTag();
        file.put("data", data);
        NbtUtils.addCurrentDataVersion(file);
        Path path = DigiCubeModeData.file(world);
        Files.createDirectories(path.getParent());
        NbtIo.writeCompressed(file, path);
    }

    /**
     * Whether the list is filled: false while it loads; then exactly this group's worlds, in order, with their
     * last-played times and the modes their lines show, or the scene fails.
     */
    private static boolean listed(SelectWorldScreen screen) {
        WorldSelectionList list = child(screen, WorldSelectionList.class);
        List<LevelSummary> shown = new ArrayList<>();
        for (WorldSelectionList.Entry entry : list.children()) {
            if (!(entry instanceof WorldSelectionList.WorldListEntry world)) return false;
            shown.add(world.getLevelSummary());
        }
        if (shown.isEmpty()) return false;
        List<String> ids = shown.stream().map(LevelSummary::getLevelId).toList();
        if (!ids.equals(WORLDS.stream().map(ListedWorld::id).toList())) throw new IllegalStateException("the list shows " + ids);
        for (int i = 0; i < WORLDS.size(); i++) {
            ListedWorld world = WORLDS.get(i);
            LevelSummary summary = shown.get(i);
            if (summary.getLastPlayed() != world.lastPlayed().toEpochMilli() || WorldListMode.of(summary) != world.mode()) {
                throw new IllegalStateException(world.id() + " is listed as last played " + summary.getLastPlayed()
                        + " in " + WorldListMode.of(summary));
            }
        }
        return true;
    }

    /** A world of the list: its folder, name, mode ({@link DigiCubeMode#UNSET} for none) and last-played time. */
    private record ListedWorld(String id, String name, DigiCubeMode mode, Instant lastPlayed) {}
}
