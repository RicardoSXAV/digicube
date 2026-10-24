package com.digicube.mixin;

import com.digicube.Constants;
import com.digicube.client.ClientScenarioRun;
import com.mojang.blaze3d.audio.DeviceList;
import com.mojang.blaze3d.audio.Library;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An unattended client scenario ({@link ClientScenarioRun}) is silent: once the audio library opens a device, the
 * OpenAL listener's gain drops to zero. The sound engine still starts, plays and stops every sound as in play; nothing
 * reaches the speakers. The game never sets that gain itself, so it holds until the library opens a device again,
 * which runs this again.
 */
@Mixin(Library.class)
public class MixinLibrary {

    @Inject(method = "init", at = @At("TAIL"))
    private void digicube$silenceScenarioRun(String deviceName, DeviceList devices, boolean directionalAudio,
                                             CallbackInfo info) {
        if (!ClientScenarioRun.active()) return;
        AL10.alListenerf(AL10.AL_GAIN, 0.0F);
        Constants.LOG.info("[client-scenario] sound silenced (listener gain {})", AL10.alGetListenerf(AL10.AL_GAIN));
    }
}
