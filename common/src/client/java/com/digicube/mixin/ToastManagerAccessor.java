package com.digicube.mixin;

import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Visible vanilla toast instances; their local animation ages have no public sampling API. */
@Mixin(ToastManager.class)
public interface ToastManagerAccessor {
    @Accessor("visibleToasts")
    List<?> digicube$visibleToasts();
}
