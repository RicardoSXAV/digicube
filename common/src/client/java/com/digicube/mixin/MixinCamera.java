package com.digicube.mixin;

import com.digicube.fabric.client.FlightFeel;
import com.digicube.fabric.client.party.RiderControls;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The camera answers a fighting mount's impacts (shudder, brief widening), and
 * on an agile flyer the flight itself (FlightFeel): it tilts into the body's banks and swings through a roll, widens
 * with the speed and shudders at the dive's top speeds. A development film ({@code FlightFilm}) stands it where its shot
 * wants it.
 */
@Mixin(Camera.class)
public abstract class MixinCamera {
    @Shadow private float xRot;
    @Shadow private float yRot;
    @Shadow @Final private Quaternionf rotation;
    @Shadow @Final private Vector3f forwards;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;
    @Shadow private int matrixPropertiesDirty;
    @Shadow @Final private static Vector3fc FORWARDS;
    @Shadow @Final private static Vector3fc UP;
    @Shadow @Final private static Vector3fc LEFT;
    @Shadow protected abstract void setRotation(float yRot, float xRot);
    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Shadow private boolean detached;

    @Inject(method="alignWithEntity(F)V",at=@At("TAIL"))
    private void digicube$impactShake(float partialTick,CallbackInfo ci) {
        double[] film=com.digicube.client.scenes.FlightFilm.camera;
        if (film!=null) {
            setRotation((float)film[3],(float)film[4]);
            setPosition(film[0],film[1],film[2]);
            detached=true;
            return;
        }
        float[] kick=RiderControls.cameraKick(partialTick);
        if (kick!=null && (kick[0]!=0 || kick[1]!=0)) setRotation(yRot+kick[0],xRot+kick[1]);
        float[] shake=FlightFeel.shake(partialTick);
        if (shake!=null) setRotation(yRot+shake[0],xRot+shake[1]);
        float roll=FlightFeel.cameraRoll(partialTick);
        if (Math.abs(roll)>1.0E-3F) {
            // A roll about the view's own axis: what the camera frames stays where it is, the horizon tilts.
            rotation.rotateZ(roll*((float)Math.PI/180F));
            FORWARDS.rotate(rotation,forwards);
            UP.rotate(rotation,up);
            LEFT.rotate(rotation,left);
            matrixPropertiesDirty|=3;
        }
    }

    @Inject(method="calculateFov(F)F",at=@At("RETURN"),cancellable=true)
    private void digicube$impactFov(float partialTick,CallbackInfoReturnable<Float> cir) {
        float[] kick=RiderControls.cameraKick(partialTick);
        float flight=FlightFeel.fov(partialTick);
        float factor=(kick!=null ? kick[2] : 1)*(1+flight);
        if (factor!=1) cir.setReturnValue(cir.getReturnValue()*factor);
    }
}
