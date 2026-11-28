package com.digicube.neoforge.mixin;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.GameRuleCommand;
import net.minecraft.world.level.gamerules.GameRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla's {@code /gamerule <rule>} query, which the mode rule's bare literal runs. */
@Mixin(GameRuleCommand.class)
public interface GameRuleCommandAccessor {
    @Invoker("queryRule")
    static <T> int digicube$queryRule(CommandSourceStack source, GameRule<T> rule) {
        throw new AssertionError("Replaced by the mixin");
    }
}
