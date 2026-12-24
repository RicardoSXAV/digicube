package com.digicube.neoforge.mixin;

import com.digicube.neoforge.entity.DigimonPathContext;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Ground beside a waterlogged block (a stair, slab, fence or leaves) with no open water around is plain ground to a
 * Digimon, as in vanilla. NeoForge asks each neighbour's fluid before its path type, so any block holding water makes
 * the ground beside it a water's edge, which a Digimon's path avoids and its straight cut and its landing refuse. With
 * no answer from the water, vanilla's own check follows, which still finds open water. Only water's own default answer
 * is dropped: other creatures, and another mod's fluid whatever its tags, keep theirs.
 */
@Mixin(WalkNodeEvaluator.class)
public abstract class MixinWalkNodeEvaluator {

    @WrapOperation(
            method = "checkNeighbourBlocks(Lnet/minecraft/world/level/pathfinder/PathfindingContext;IIILnet/minecraft/world/level/pathfinder/PathType;)Lnet/minecraft/world/level/pathfinder/PathType;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;getAdjacentBlockPathType(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/level/pathfinder/PathType;)Lnet/minecraft/world/level/pathfinder/PathType;"))
    private static PathType digicube$waterByPathType(FluidState fluid, BlockGetter level, BlockPos pos, Mob mob, PathType type,
                                                     Operation<PathType> original, @Local(argsOnly = true) PathfindingContext context) {
        PathType answer = original.call(fluid, level, pos, mob, type);
        return answer == PathType.WATER_BORDER && fluid.getType().isSame(Fluids.WATER)
                && ((DigimonPathContext) context).digicube$forDigimon() ? null : answer;
    }
}
