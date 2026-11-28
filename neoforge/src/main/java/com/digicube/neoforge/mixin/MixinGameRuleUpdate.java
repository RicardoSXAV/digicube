package com.digicube.neoforge.mixin;

import com.digicube.mode.DigiCubeMode;
import com.digicube.neoforge.bind.GameRuleBinding;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.jsonrpc.methods.GameRulesService;
import net.minecraft.world.level.gamerules.GameRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The management protocol states the mode rule's type as Fabric's enum type ({@link GameRuleBinding#managedCodec}). */
@Mixin(GameRulesService.GameRuleUpdate.class)
public abstract class MixinGameRuleUpdate {
    @SuppressWarnings({"unchecked", "rawtypes"})
    @ModifyReturnValue(method = "getValueAndTypeCodec", at = @At("RETURN"))
    private static <T> MapCodec<? extends GameRulesService.GameRuleUpdate<T>> digicube$modeType(
            MapCodec<? extends GameRulesService.GameRuleUpdate<T>> original, GameRule<T> rule) {
        if (!GameRuleBinding.isModeRule(rule)) return original;
        MapCodec<? extends GameRulesService.GameRuleUpdate<DigiCubeMode>> vanilla = (MapCodec) original;
        return (MapCodec) GameRuleBinding.managedCodec(vanilla);
    }
}
