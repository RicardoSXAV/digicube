package com.digicube.neoforge.mixin.client;

import com.digicube.neoforge.client.bind.ClientScreenBinding;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The end of a screen's initialisation, at Fabric's {@code ScreenEvents.AFTER_INIT} points: the tail of
 * {@code init(int, int)}, on every call, and of {@code resize}. NeoForge's {@code ScreenEvent.Init.Post} skips a
 * re-initialisation and a resize, and comes before the elements are repositioned.
 */
@Mixin(Screen.class)
public abstract class MixinScreenInit {

    @Inject(method = {"init(II)V", "resize(II)V"}, at = @At("TAIL"))
    private void digicube$afterInit(int width, int height, CallbackInfo info) {
        ClientScreenBinding.afterInit((Screen) (Object) this);
    }
}
