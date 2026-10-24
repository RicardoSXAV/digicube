package com.digicube.fabric.registry;

import com.digicube.registry.DCCreativeTabEntries;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTab;

/** Fabric registration of the Creative tab and vanilla category entries that {@link DCCreativeTabEntries} declares. */
public final class DCCreativeTabs {

    /** The shared home for all player-facing DigiCube items in Creative mode. */
    public static final CreativeModeTab MAIN = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB, DCCreativeTabEntries.MAIN_ID,
            FabricCreativeModeTab.builder()
                    .title(DCCreativeTabEntries.mainTitle())
                    .icon(DCCreativeTabEntries::mainIcon)
                    .displayItems((parameters, output) -> output.acceptAll(DCCreativeTabEntries.mainStacks()))
                    .build());

    private DCCreativeTabs() {}

    /** Registers the tab and category entries after the shared item registry is initialized. */
    public static void init() {
        for (DCCreativeTabEntries.Placement placement : DCCreativeTabEntries.placements()) {
            CreativeModeTabEvents.modifyOutputEvent(placement.tab()).register(output -> {
                if (placement.after() == null) output.acceptAll(placement.stacks().get());
                else output.insertAfter(placement.after(), placement.stacks().get());
            });
        }
    }
}
