package com.digicube.mixin;

import net.minecraft.client.gui.components.toasts.Toast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The exact elapsed age vanilla passes to a toast after its slide has completed, independent of the game clock. */
@Mixin(targets = "net.minecraft.client.gui.components.toasts.ToastManager$ToastInstance")
public interface ToastInstanceAccessor {
    @Accessor("toast")
    Toast digicube$toast();

    @Accessor("visiblePortion")
    float digicube$visiblePortion();

    @Accessor("fullyVisibleFor")
    long digicube$fullyVisibleFor();

    @Accessor("fullyVisibleFor")
    void digicube$fullyVisibleFor(long age);
}
