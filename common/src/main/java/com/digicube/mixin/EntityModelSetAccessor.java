package com.digicube.mixin;

import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Every model layer the client baked, for the client dump: vanilla has no getter for the whole map. */
@Mixin(EntityModelSet.class)
public interface EntityModelSetAccessor {
    @Accessor("roots")
    Map<ModelLayerLocation, LayerDefinition> digicube$roots();
}
