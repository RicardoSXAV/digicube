package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.EventPlayerBinding;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The server's item and block use callbacks at Fabric's points, the heads of {@code useItem} and {@code useItemOn}:
 * before vanilla's spectator and cooldown checks and NeoForge's {@code RightClickItem} and {@code RightClickBlock}.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class MixinServerPlayerGameModeUse {

    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void digicube$useItem(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                                  CallbackInfoReturnable<InteractionResult> info) {
        InteractionResult result = EventPlayerBinding.useItem(player, level, hand);
        if (result != InteractionResult.PASS) info.setReturnValue(result);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void digicube$useBlock(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                                   BlockHitResult hit, CallbackInfoReturnable<InteractionResult> info) {
        InteractionResult result = EventPlayerBinding.useBlock(player, level, hand, hit);
        if (result != InteractionResult.PASS) info.setReturnValue(result);
    }
}
