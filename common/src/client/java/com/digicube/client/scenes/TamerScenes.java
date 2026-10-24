package com.digicube.client.scenes;

import com.digicube.party.PartySavedData;
import com.digicube.registry.DCItems;
import com.digicube.starter.StarterFlow;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Group {@code tamer}: the first screens a tamer meets, reached as a player reaches them, with the HUD hidden. The
 * Partner Link is offered again through the code {@code /digicube starter} runs and opened by the starter flow; the
 * first starter is picked with a click on its tile, and the screen is captured with the choice made. Then the tamer is
 * staged ({@link StagedTamer}) and the Digivice used from the hand: the server answers with the snapshot that opens it,
 * caught at a fixed tick of its boot and once more, opened afresh, with the Analyzer's first page up. Screens are found
 * by their titles and reached through the server's payloads and vanilla window input ({@link SceneInput}), so no
 * loader's screen class is named here.
 */
final class TamerScenes {

    private static final String GROUP = "tamer";
    private static final String PARTNER_LINK = "gui.digicube.starter.title";
    private static final String LINK_READY = "gui.digicube.starter.link";
    private static final String DIGIVICE = "gui.digicube.party.title";
    /** The first tile of the Partner Link's strip, in GUI units of the held frame: the panel is centred. */
    private static final int FIRST_TILE_X = 178;
    private static final int FIRST_TILE_Y = 174;
    /** Screen ticks from the pick to the capture: faded in, the choice locked and its model turned to face. */
    private static final int STARTER_TICKS = 20;
    /** Screen ticks from the Digivice opening to the capture: its display half lit (the boot takes ten). */
    private static final int BOOT_TICKS = 4;
    /** Screen ticks from the Digivice opening to the capture: booted, the first entry's profile decoded. */
    private static final int ANALYZER_TICKS = 40;

    private TamerScenes() {}

    static List<Scene> scenes() {
        return List.of(
                Scene.world(GROUP, "starter", STARTER_TICKS, TamerScenes::starter),
                Scene.world(GROUP, "digivice_boot", BOOT_TICKS, TamerScenes::boot),
                Scene.world(GROUP, "digivice_analyzer", ANALYZER_TICKS, TamerScenes::analyzer));
    }

    /** The Partner Link, offered as {@code /digicube starter} offers it, with the first starter picked on it. */
    private static void starter(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        quiet(minecraft);
        // Not SceneContext.onServer: its wait can end a tick after the starter flow opens the screen, and the pick must
        // land on the tick the Partner Link is first seen so that the capture comes at one screen tick on every run.
        AtomicReference<StarterFlow.Eligibility> offered = new AtomicReference<>();
        MinecraftServer server = minecraft.getSingleplayerServer();
        server.execute(() -> offered.set(StarterFlow.offer(server, StagedTamer.tamer(server), false)));
        context.until(client -> {
            StarterFlow.Eligibility eligibility = offered.get();
            if (eligibility != null && !eligibility.eligible()) {
                throw new IllegalStateException("the Partner Link was not offered: " + eligibility);
            }
            Screen screen = client.gui.screen();
            if (!titled(screen, PARTNER_LINK)) return false;
            trace(client, "before pick");
            click(screen, FIRST_TILE_X, FIRST_TILE_Y);
            trace(client, "after pick");
            if (screen.children().stream().noneMatch(child -> says(child, LINK_READY))) {
                throw new IllegalStateException("the click on the first tile picked no starter");
            }
            return true;
        });
    }

    /** The Partner Link put off with its Esc, the tamer staged, and the Digivice used: its boot. */
    private static void boot(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        quiet(minecraft);
        escape(minecraft, PARTNER_LINK);
        context.onServer(StagedTamer::stage);
        context.until(TamerScenes::useDigivice);
        context.until(TamerScenes::digiviceOpen);
    }

    /** The Digivice put away with its Esc and used again: booted, on the Analyzer's first page. */
    private static void analyzer(SceneContext context) {
        Minecraft minecraft = context.minecraft();
        quiet(minecraft);
        escape(minecraft, DIGIVICE);
        context.until(putAway());
        context.until(TamerScenes::useDigivice);
        context.until(TamerScenes::digiviceOpen);
    }

    /**
     * The server has handled the Digivice's close: used again before that, the late close would leave the open screen
     * fed with closed snapshots (no record, no reserve).
     */
    private static Predicate<Minecraft> putAway() {
        AtomicReference<CompletableFuture<Boolean>> asked = new AtomicReference<>();
        return minecraft -> {
            if (asked.get() == null) {
                MinecraftServer server = minecraft.getSingleplayerServer();
                asked.set(server.submit(() -> PartySavedData.get(server).session(StagedTamer.tamer(server).getUUID()).open));
            }
            if (!asked.get().isDone()) return false;
            boolean open = asked.getAndSet(null).join();
            return !open;
        };
    }

    /** The HUD hidden and no toast showing: these scenes are the screens alone over the world. */
    private static void quiet(Minecraft minecraft) {
        Hud hud = minecraft.gui.hud;
        if (!hud.isHidden()) hud.toggle();
        minecraft.gui.toastManager().clear();
    }

    /** Uses the Digivice in the main hand as the use key does, once it is there and no screen is open. */
    private static boolean useDigivice(Minecraft minecraft) {
        if (minecraft.gui.screen() != null || !minecraft.player.getMainHandItem().is(DCItems.DIGIVICE)) return false;
        minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
        return true;
    }

    private static boolean digiviceOpen(Minecraft minecraft) {
        return titled(minecraft.gui.screen(), DIGIVICE);
    }

    /** Closes the screen titled {@code title} with its own Esc. */
    private static void escape(Minecraft minecraft, String title) {
        Screen screen = minecraft.gui.screen();
        if (!titled(screen, title)) throw new IllegalStateException("expected " + title + " open, found " + name(screen));
        screen.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
        if (minecraft.gui.screen() == screen) throw new IllegalStateException(title + " stayed open after Esc");
    }

    private static void click(Screen screen, int x, int y) {
        MouseButtonEvent event = new MouseButtonEvent(x + 0.5, y + 0.5, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
        screen.mouseClicked(event, false);
        screen.mouseReleased(event);
    }

    static void trace(Minecraft minecraft, String phase) {
        Screen screen = minecraft.gui.screen();
        if (!titled(screen, PARTNER_LINK)) return;
        try {
            var field = screen.getClass().getDeclaredField("age");
            field.setAccessible(true);
            com.digicube.Constants.LOG.info("[client-scenario] starter diagnostic {} age={}", phase, field.getInt(screen));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static boolean titled(Screen screen, String key) {
        return screen != null && translates(screen.getTitle(), key);
    }

    private static boolean says(GuiEventListener child, String key) {
        return child instanceof AbstractWidget widget && translates(widget.getMessage(), key);
    }

    private static boolean translates(Component text, String key) {
        return text.getContents() instanceof TranslatableContents contents && contents.getKey().equals(key);
    }

    private static String name(Screen screen) {
        return screen == null ? "none" : screen.getClass().getSimpleName();
    }
}
