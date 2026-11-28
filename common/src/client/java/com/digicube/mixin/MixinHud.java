package com.digicube.mixin;

import com.digicube.fabric.client.digivice.RecallVisuals;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Keeps recalled item-name state on the same HUD instance that ticks and draws it. */
@Mixin(Hud.class)
public abstract class MixinHud implements RecallVisuals.HudAccess {
    @Shadow private ItemStack lastToolHighlight;

    @Override public boolean digicube$hideRecalledName() { return RecallVisuals.hides(lastToolHighlight); }

    @Override public void digicube$replayHighlight() { lastToolHighlight = ItemStack.EMPTY; }
}
