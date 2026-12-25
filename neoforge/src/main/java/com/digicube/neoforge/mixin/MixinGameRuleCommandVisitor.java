package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.GameRuleBinding;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.level.gamerules.GameRule;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code /gamerule} builds each rule's children in this visitor, around a {@code value} argument the mode rule does not
 * have: for that rule it builds one literal per value instead ({@link GameRuleBinding#registerCommand}).
 */
@Mixin(targets = "net.minecraft.server.commands.GameRuleCommand$1")
public abstract class MixinGameRuleCommandVisitor {
    @Shadow @Final LiteralArgumentBuilder<CommandSourceStack> val$base;

    @Inject(method = "visit", at = @At("HEAD"), cancellable = true)
    private <T> void digicube$modeLiterals(GameRule<T> rule, CallbackInfo info) {
        if (!GameRuleBinding.isModeRule(rule)) return;
        GameRuleBinding.registerCommand(val$base);
        info.cancel();
    }
}
