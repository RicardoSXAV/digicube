package com.digicube.neoforge.mixin;

import com.digicube.neoforge.client.bind.ClientEventLifecycleBinding;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The start and end of a client tick at Fabric's points, the head and the return of {@code Minecraft.tick}, on every
 * tick: NeoForge's {@code ClientTickEvent} skips the ticks before the game finishes loading and ends the tick before
 * the shared end-of-tick hook ({@code com.digicube.mixin.MixinMinecraft}) instead of after it.
 */
@Mixin(Minecraft.class)
public class MixinMinecraftTicks {

    @Inject(method = "tick", at = @At("HEAD"))
    private void digicube$startClientTick(CallbackInfo info) {
        ClientEventLifecycleBinding.startClientTick((Minecraft) (Object) this);
    }

    /**
     * Mixin applies injectors in ascending {@code order}, and each one at a return goes in just before it, so this one,
     * applied after every default-order injector, runs after the shared end-of-tick hook, as Fabric's end does.
     */
    @Inject(method = "tick", at = @At("RETURN"), order = 1100)
    private void digicube$endClientTick(CallbackInfo info) {
        ClientEventLifecycleBinding.endClientTick((Minecraft) (Object) this);
    }
}
