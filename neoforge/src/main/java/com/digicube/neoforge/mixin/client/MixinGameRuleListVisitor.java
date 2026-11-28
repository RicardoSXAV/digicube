package com.digicube.neoforge.mixin.client;

import com.digicube.mode.DigiCubeMode;
import com.digicube.neoforge.bind.GameRuleBinding;
import com.digicube.neoforge.client.mode.ModeRuleEntry;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.screens.worldselection.AbstractGameRulesScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.world.level.gamerules.GameRule;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Locale;

/**
 * The visitor that fills the Game Rules screens (Create World's and the in-world one). Vanilla and NeoForge list only
 * boolean, integer and NeoForge-typed rules; the mode rule visits this one as a {@link GameRuleBinding.ModeVisitor}
 * and is listed with a {@link ModeRuleEntry}, its default named in its tooltip as the button names it.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.worldselection.AbstractGameRulesScreen$RuleList$1")
public abstract class MixinGameRuleListVisitor implements GameRuleBinding.ModeVisitor {
    @Shadow @Final AbstractGameRulesScreen.RuleList this$1;

    @Shadow
    private <T> void addEntry(GameRule<T> gameRule, AbstractGameRulesScreen.EntryFactory<T> factory) {
        throw new AssertionError("Replaced by the mixin");
    }

    @Override
    public void digicube$visitMode(GameRule<DigiCubeMode> rule) {
        addEntry(rule, (name, tooltip, narration, mode) -> new ModeRuleEntry(
                ((GameRuleListAccessor) this$1).digicube$screen(), name, tooltip, mode, rule.getDescriptionId()));
    }

    @WrapOperation(method = "addEntry", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/gamerules/GameRule;serialize(Ljava/lang/Object;)Ljava/lang/String;"))
    private <T> String digicube$modeValueName(GameRule<T> rule, T value, Operation<String> original) {
        String serialized = original.call(rule, value);
        if (!GameRuleBinding.isModeRule(rule)) return serialized;
        String key = rule.getDescriptionId() + "." + serialized.toLowerCase(Locale.ROOT);
        return Language.getInstance().has(key) ? I18n.get(key) : serialized;
    }
}
