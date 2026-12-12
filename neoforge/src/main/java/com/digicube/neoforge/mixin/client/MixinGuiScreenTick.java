package com.digicube.neoforge.mixin.client;

import com.digicube.neoforge.client.bind.ClientScreenBinding;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The open screen's tick, where Fabric's {@code ScreenEvents.afterTick} runs: right after {@code Gui.tick} ticks it,
 * for the screen that was ticked even if its tick opened another. NeoForge has no screen tick event.
 */
@Mixin(Gui.class)
public abstract class MixinGuiScreenTick {

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;tick()V"))
    private void digicube$afterScreenTick(Screen screen, Operation<Void> original) {
        original.call(screen);
        ClientScreenBinding.afterTick(screen);
    }
}
