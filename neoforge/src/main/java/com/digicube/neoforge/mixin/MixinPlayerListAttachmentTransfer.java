package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.AttachmentBinding;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * NeoForge's respawn event does not name the old player, and NeoForge copies only saved attachments to the new one: the
 * combat marks' readouts are copied here ({@link AttachmentBinding#transfer}) at the end of a respawn that keeps all
 * the player's data (leaving the End), where Fabric's attachment API copies a player's attachments. A death copies none.
 */
@Mixin(PlayerList.class)
public abstract class MixinPlayerListAttachmentTransfer {
    @Inject(method = "respawn", at = @At("TAIL"))
    private void digicube$transferAttachments(ServerPlayer oldPlayer, boolean keepAllPlayerData,
                                              Entity.RemovalReason removalReason,
                                              CallbackInfoReturnable<ServerPlayer> result) {
        if (keepAllPlayerData) AttachmentBinding.transfer(oldPlayer, result.getReturnValue());
    }
}
