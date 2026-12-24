package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.AttachmentBinding;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No NeoForge event follows a dimension change with both bodies, and NeoForge copies only saved attachments to the new
 * one: the combat marks' readouts are copied here ({@link AttachmentBinding#transfer}), where Fabric's attachment API
 * copies a body's attachments, once the new body is in its level.
 */
@Mixin(Entity.class)
public abstract class MixinEntityAttachmentTransfer {
    @Inject(method = "teleportCrossDimension", at = @At("RETURN"))
    private void digicube$transferAttachments(ServerLevel oldLevel, ServerLevel newLevel, TeleportTransition transition,
                                              CallbackInfoReturnable<Entity> result) {
        Entity newEntity = result.getReturnValue();
        if (newEntity != null) AttachmentBinding.transfer((Entity) (Object) this, newEntity);
    }
}
