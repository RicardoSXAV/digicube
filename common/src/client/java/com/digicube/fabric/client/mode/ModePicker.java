package com.digicube.fabric.client.mode;

import com.digicube.mode.DigiCubeMode;
import com.digicube.platform.Services;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.layouts.SpacerElement;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * What the DigiCube Mode section shows and holds: the label with its info key, the note, the Classic and Tamer
 * buttons, the mode picked so far in the screen's {@link WorldCreationUiState}, and the flash of a turned-away Enter.
 * The section's screen hooks find it through its buttons.
 */
final class ModePicker {
    /** The layout's units: the info key five after the label, the note three under it, the buttons six under that. */
    private static final int LABEL_GAP = 5, NOTE_GAP = 3, BUTTONS_GAP = 6, BUTTON_WIDTH = 101, BUTTON_HEIGHT = 20, BUTTON_SPACING = 8;
    /** How long both buttons flash after Enter was turned away, in client ticks: three blinks. */
    static final int FLASH_TICKS = 18;

    private final WorldCreationUiState state;
    final InfoKey info = new InfoKey();
    final ModeButton classic, tamer;
    int flash;

    ModePicker(CreateWorldScreen screen) {
        this.state = screen.getUiState();
        this.classic = new ModeButton(this, DigiCubeMode.CLASSIC, BUTTON_WIDTH, BUTTON_HEIGHT);
        this.tamer = new ModeButton(this, DigiCubeMode.TAMER, BUTTON_WIDTH, BUTTON_HEIGHT);
    }

    LinearLayout layout(Font font) {
        LinearLayout column = LinearLayout.vertical();
        LinearLayout label = LinearLayout.horizontal();
        label.addChild(new StringWidget(Component.translatable("gui.digicube.mode.label"), font), settings -> settings.paddingTop(2));
        label.addChild(SpacerElement.width(LABEL_GAP));
        label.addChild(info);
        column.addChild(label);
        column.addChild(SpacerElement.height(NOTE_GAP));
        column.addChild(new StringWidget(Component.translatable("gui.digicube.mode.note").withStyle(ChatFormatting.GRAY), font));
        column.addChild(SpacerElement.height(BUTTONS_GAP));
        LinearLayout buttons = LinearLayout.horizontal().spacing(BUTTON_SPACING);
        buttons.addChild(classic);
        buttons.addChild(tamer);
        column.addChild(buttons);
        return column;
    }

    /** The mode picked so far: {@link DigiCubeMode#UNSET} until a button (or the Game Rules screen) sets one. */
    DigiCubeMode picked() {
        return mode(state);
    }

    void pick(DigiCubeMode mode) {
        GameRules rules = state.getGameRules();
        rules.set(Services.PLATFORM.modeRule(), mode, null);
        state.setGameRules(rules);
        flash = 0;
    }

    /** Whether the buttons show the yellow flash now: on for three ticks, off for three, from the refusal on. */
    boolean flashing() {
        return flash > 0 && (FLASH_TICKS - flash) / 3 % 2 == 0;
    }

    static DigiCubeMode mode(WorldCreationUiState state) {
        return state.getGameRules().get(Services.PLATFORM.modeRule());
    }
}
