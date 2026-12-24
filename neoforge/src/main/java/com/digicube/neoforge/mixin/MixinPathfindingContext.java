package com.digicube.neoforge.mixin;

import com.digicube.entity.DigimonEntity;
import com.digicube.neoforge.entity.DigimonPathContext;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers whether the path types are read for a Digimon, which {@link MixinWalkNodeEvaluator} asks. */
@Mixin(PathfindingContext.class)
public abstract class MixinPathfindingContext implements DigimonPathContext {

    @Unique
    private boolean digicube$digimon;

    @Inject(method = "<init>(Lnet/minecraft/world/level/CollisionGetter;Lnet/minecraft/world/entity/Mob;)V", at = @At("TAIL"))
    private void digicube$remember(CollisionGetter level, Mob mob, CallbackInfo info) {
        digicube$digimon = mob instanceof DigimonEntity;
    }

    @Override
    public boolean digicube$forDigimon() {
        return digicube$digimon;
    }
}
