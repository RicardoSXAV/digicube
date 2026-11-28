package com.digicube.neoforge.client.mode;

import com.digicube.mode.DigiCubeMode;
import com.digicube.neoforge.bind.GameRuleBinding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.AbstractGameRulesScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.gamerules.GameRule;

import java.util.List;
import java.util.Locale;

/**
 * The mode rule's row in a Game Rules screen, the row Fabric's game rule API gives an enum rule: the rule's name
 * wrapped at 131 pixels, and a button naming the value ({@code gamerule.digicube.mode.tamer}) that sets the next one
 * in declaration order when pressed.
 */
public final class ModeRuleEntry extends AbstractGameRulesScreen.GameRuleEntry {
    private static final int LABEL_WIDTH = 131;

    private final List<FormattedCharSequence> label;
    private final String rootTranslationKey;
    private final Button button;

    public ModeRuleEntry(AbstractGameRulesScreen screen, Component name, List<FormattedCharSequence> tooltip,
                         GameRule<DigiCubeMode> rule, String rootTranslationKey) {
        screen.super(tooltip, name);
        this.label = Minecraft.getInstance().font.split(name, LABEL_WIDTH);
        this.rootTranslationKey = rootTranslationKey;
        this.button = Button.builder(valueName(screen.gameRules.get(rule)), pressed -> {
            screen.gameRules.set(rule, GameRuleBinding.cycle(screen.gameRules.get(rule)), null);
            pressed.setMessage(valueName(screen.gameRules.get(rule)));
        }).bounds(10, 5, 42, 20).build();
        children.add(button);
    }

    private Component valueName(DigiCubeMode value) {
        return Component.translatableWithFallback(rootTranslationKey + "." + value.name().toLowerCase(Locale.ROOT), value.toString());
    }

    @Override
    protected void extractLabel(GuiGraphicsExtractor graphics, int rowTop, int rowLeft) {
        var font = Minecraft.getInstance().font;
        if (label.size() == 1) {
            graphics.text(font, label.get(0), rowLeft, rowTop + 5, -1);
        } else if (label.size() >= 2) {
            graphics.text(font, label.get(0), rowLeft, rowTop, -1);
            graphics.text(font, label.get(1), rowLeft, rowTop + 10, -1);
        }
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
        extractLabel(graphics, getContentY(), getContentX());
        button.setX(getContentRight() - 44);
        button.setY(getContentY());
        button.extractRenderState(graphics, mouseX, mouseY, a);
    }
}
