package com.digicube.neoforge.mixin.client;

import com.digicube.neoforge.bind.EventPlayerBinding;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The client's item and block use callbacks at Fabric's points: item use after the spectator check, before the carried
 * item is sent; block use before the prediction, skipped for a spectator. Only {@code SUCCESS} sends the item use
 * packet and only an answer that consumes the action sends the block one. NeoForge's {@code RightClickItem} and
 * {@code RightClickBlock} fire inside the prediction, which sends the packet whatever they answer.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class MixinMultiPlayerGameModeUse {

    @Shadow
    private void startPrediction(ClientLevel level, PredictiveAction action) {
        throw new AssertionError();
    }

    @Inject(method = "useItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;ensureHasSentCarriedItem()V", ordinal = 0),
            cancellable = true)
    private void digicube$useItem(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> info) {
        InteractionResult result = EventPlayerBinding.useItem(player, player.level(), hand);
        if (result == InteractionResult.PASS) return;
        if (result == InteractionResult.SUCCESS) {
            startPrediction((ClientLevel) player.level(),
                    sequence -> new ServerboundUseItemPacket(hand, sequence, player.getYRot(), player.getXRot()));
        }
        info.setReturnValue(result);
    }

    @Inject(method = "useItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;startPrediction("
                    + "Lnet/minecraft/client/multiplayer/ClientLevel;"
                    + "Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V"),
            cancellable = true)
    private void digicube$useBlock(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                   CallbackInfoReturnable<InteractionResult> info) {
        if (player.isSpectator()) return;
        InteractionResult result = EventPlayerBinding.useBlock(player, player.level(), hand, hit);
        if (result == InteractionResult.PASS) return;
        if (result.consumesAction()) {
            startPrediction((ClientLevel) player.level(),
                    sequence -> new ServerboundUseItemOnPacket(hand, hit, sequence));
        }
        info.setReturnValue(result);
    }
}
