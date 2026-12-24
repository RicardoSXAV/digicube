package com.digicube.neoforge.mixin;

import com.digicube.neoforge.bind.EventLifecycleBinding;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An entity starting and stopping being tracked in a server level, at Fabric's points: the end of
 * {@code onTrackingStart} and the head of {@code onTrackingEnd}. NeoForge has no event there: its
 * {@code EntityJoinLevelEvent} comes before tracking and not again when a chunk's entities come back into reach, and
 * its {@code EntityLeaveLevelEvent} comes at the end of {@code onTrackingEnd}, once the entity has left the level.
 */
@Mixin(targets = "net.minecraft.server.level.ServerLevel$EntityCallbacks")
public abstract class MixinServerLevelEntityCallbacks {
    @Shadow
    @Final
    ServerLevel this$0;

    @Inject(method = "onTrackingStart(Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void digicube$entityLoad(Entity entity, CallbackInfo info) {
        EventLifecycleBinding.entityLoad(entity, this$0);
    }

    @Inject(method = "onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"))
    private void digicube$entityUnload(Entity entity, CallbackInfo info) {
        EventLifecycleBinding.entityUnload(entity, this$0);
    }
}
