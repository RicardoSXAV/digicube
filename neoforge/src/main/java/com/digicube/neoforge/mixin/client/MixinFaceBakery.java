package com.digicube.neoforge.mixin.client;

import com.digicube.Constants;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.neoforged.neoforge.client.model.quad.BakedNormals;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lights DigiCube's own model faces as vanilla does: by the quad's direction, the nearest axis. NeoForge's
 * {@code FaceBakery} bakes each face's geometric normal into its quad and lights the face by that instead, so a turned
 * element (the Digivice's antenna) shades differently in every pose; and it does not normalise a baked normal as
 * vanilla does the direction's, so a whole item shades wrongly under a scaled matrix (the Digivice in a recall's
 * flight). A quad with a DigiCube sprite is baked with {@link BakedNormals#UNSPECIFIED}, NeoForge's value for "use the
 * direction"; every other quad keeps its normal. The face data of a model JSON has no such setting, and a NeoForge
 * model loader would have to be named in every shared model file.
 */
@Mixin(FaceBakery.class)
public abstract class MixinFaceBakery {
    @ModifyExpressionValue(method = "bakeQuad*", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/client/model/quad/BakedNormals;of(I)Lnet/neoforged/neoforge/client/model/quad/BakedNormals;"))
    private static BakedNormals digicube$lightByDirection(BakedNormals normals,
                                                          @Local(argsOnly = true) BakedQuad.MaterialInfo material) {
        boolean own = material.sprite().contents().name().getNamespace().equals(Constants.MOD_ID);
        return own ? BakedNormals.UNSPECIFIED : normals;
    }
}
