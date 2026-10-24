package com.digicube.fabric.client.mode;

import com.digicube.platform.ClientServices;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * The DigiCube Mode section at the foot of Create World's Game tab: the label with its info key, the note, and the
 * Classic and Tamer buttons, none picked at first. A pick writes the game rule {@code digicube:mode} into the screen's
 * {@link WorldCreationUiState}, which vanilla copies into the new world (the server side is
 * {@link com.digicube.mode.DigiCubeModes}). Until a mode is picked Create New World stays inactive, and Enter, which
 * would create the world, moves the focus to Classic and flashes both buttons instead. The section's widgets and pick
 * are {@link ModePicker}'s; this class holds the screen's hooks.
 */
public final class ModeSection {
    private static final String CREATE_KEY = "selectWorld.create";

    private ModeSection() {}

    /** Builds the section under the last of {@code grid}'s rows: the Game tab's, as the tab is built. */
    public static void addTo(GridLayout grid, CreateWorldScreen screen) {
        ModePicker section = new ModePicker(screen);
        int[] rows = {0};
        grid.visitChildren(child -> rows[0]++);
        grid.addChild(section.layout(Minecraft.getInstance().font), rows[0], 0);
    }

    // ---------- the screen's hooks ----------

    /** Wires a Create World screen up each time it is built: the create guard, the Enter guard and the cards. */
    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof CreateWorldScreen create)) return;
            ScreenEvents.afterTick(create).register(s -> tick(create));
            ScreenEvents.afterExtract(create).register((s, graphics, mouseX, mouseY, partial) -> {
                ModePicker section = section(create);
                if (section != null && section.info.open())
                    ModeCards.draw(graphics, ClientServices.PLATFORM.font(create), create.width, section.info.getY(), section.picked());
            });
            ScreenKeyboardEvents.allowKeyPress(create).register((s, key) -> allowKey(create, key));
            tick(create);
        });
    }

    /** The section of the Game tab while it is on screen, found through its widgets; null on another tab. */
    static ModePicker section(CreateWorldScreen screen) {
        for (AbstractWidget widget : ClientServices.PLATFORM.widgets(screen)) if (widget instanceof ModeButton button) return button.section;
        return null;
    }

    /** Create New World waits for a mode, and says so; the flash counts down. */
    private static void tick(CreateWorldScreen screen) {
        boolean chosen = ModePicker.mode(screen.getUiState()).chosen();
        for (AbstractWidget widget : ClientServices.PLATFORM.widgets(screen)) {
            if (widget instanceof Button button && button.getMessage().getContents() instanceof TranslatableContents text
                    && text.getKey().equals(CREATE_KEY)) {
                button.active = chosen;
                button.setTooltip(chosen ? null : Tooltip.create(Component.translatable("gui.digicube.mode.blocked")));
            }
        }
        ModePicker section = section(screen);
        if (section != null && section.flash > 0) section.flash--;
    }

    /**
     * Enter that would create the world while no mode is picked (in the name box, on the info key, on an inactive
     * button, on nothing that takes Enter itself) is turned away: the focus goes to Classic and both buttons flash.
     */
    private static boolean allowKey(CreateWorldScreen screen, KeyEvent key) {
        if (!key.isConfirmation() || ModePicker.mode(screen.getUiState()).chosen()) return true;
        // an active button takes Enter itself; an inactive one lets it fall through to the screen, which would create
        if (screen.getFocused() instanceof AbstractButton button && button.isActive()) return true;
        refuse(screen);
        return false;
    }

    /** A create request with no mode picked: the focus goes to Classic and both buttons flash. */
    static void refuse(CreateWorldScreen screen) {
        ModePicker section = section(screen);
        if (section == null) return;
        screen.setFocused(section.classic);
        section.flash = ModePicker.FLASH_TICKS;
    }
}
