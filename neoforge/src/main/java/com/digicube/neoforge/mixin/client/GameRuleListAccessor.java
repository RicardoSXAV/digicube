package com.digicube.neoforge.mixin.client;

import net.minecraft.client.gui.screens.worldselection.AbstractGameRulesScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The Game Rules screen a rule list belongs to, which the mode rule's entry edits. */
@Mixin(AbstractGameRulesScreen.RuleList.class)
public interface GameRuleListAccessor {
    @Accessor("this$0")
    AbstractGameRulesScreen digicube$screen();
}
