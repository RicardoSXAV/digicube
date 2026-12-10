package com.digicube.neoforge.client;

import com.digicube.fabric.client.digivice.RecallVisuals;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The Fabric module's {@code MixinHud} on NeoForge: the selected item's name waits for a recalled Digivice to land,
 * then shows as for any newly held item. NeoForge's {@code Hud} draws that name only from its
 * {@link VanillaGuiLayers#SELECTED_ITEM_NAME} layer, which calls the two-argument {@code extractSelectedItemName}
 * NeoForge adds (Fabric's mixin names the one-argument method vanilla calls). Wrapping that layer skips the same draw
 * while the shared check holds it back, and keeps the layer's place and its own conditions (the HUD shown, not in
 * spectator mode).
 */
public final class SelectedItemNameLayer {

    private SelectedItemNameLayer() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterGuiLayersEvent.class, event ->
                event.wrapLayer(VanillaGuiLayers.SELECTED_ITEM_NAME, vanilla -> (graphics, delta) -> {
                    if (!((RecallVisuals.HudAccess) Minecraft.getInstance().gui.hud).digicube$hideRecalledName())
                        vanilla.render(graphics, delta);
                }));
    }
}
