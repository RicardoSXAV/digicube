package com.digicube.fabric.mixin;

import com.digicube.client.MountCameraDistance;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Applies shared mount framing before vanilla clips the camera against walls. */
@Mixin(Camera.class)
public abstract class MixinCamera {
    @ModifyVariable(method="getMaxZoom(F)F",at=@At("HEAD"),argsOnly=true)
    private float digicube$mountDistance(float distance) {
        return MountCameraDistance.adjust(distance);
    }
}
