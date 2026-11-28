package com.digicube.mixin;

import com.digicube.entity.CombatMarkTracking;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No event exposes the tracker's ordinary send, its dirty-data movement gate or its consumption of pending changes. */
@Mixin(ServerEntity.class)
public abstract class MixinServerEntity {
    @Shadow @Final private Entity entity;

    /**
     * The ordinary send, each tick: the readouts go to the mark store right after the body's data is prepared, so they
     * leave in the same flush as the entity data of that tick. Pairing prepares the data too (sendPairingData), but its
     * new client is not sent a readout before the spawn packet, and the clients already tracking get nothing from it.
     */
    @Inject(method = "sendChanges", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;updateDataBeforeSync()V", shift = At.Shift.AFTER))
    private void digicube$sendMarks(CallbackInfo ci) {
        if (entity instanceof CombatMarkTracking marks) marks.digicube$sendMarks();
    }

    /** A changed mark opens the same gate as dirty entity data, without forcing the velocity path via needsSync. */
    @ModifyExpressionValue(method = "sendChanges", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/syncher/SynchedEntityData;isDirty()Z"))
    private boolean digicube$includeMarkChanges(boolean dirty) {
        return dirty || entity instanceof CombatMarkTracking marks && marks.digicube$marksDirty();
    }

    /** Pairing does not pack dirty data; only this ordinary send consumes a pending mark update. */
    @Inject(method = "sendDirtyEntityData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/syncher/SynchedEntityData;packDirty()Ljava/util/List;",
            shift = At.Shift.AFTER))
    private void digicube$consumeMarkChanges(CallbackInfo ci) {
        if (entity instanceof CombatMarkTracking marks) marks.digicube$clearMarksDirty();
    }
}
