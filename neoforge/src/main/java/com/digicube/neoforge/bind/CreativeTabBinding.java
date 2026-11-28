package com.digicube.neoforge.bind;

import com.digicube.registry.DCCreativeTabEntries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Fabric API {@code creativetab.v1} on NeoForge: DigiCube's Creative tab and its entries in vanilla tabs, both as
 * {@link DCCreativeTabEntries} declares them. The tab registers in the Creative tab register event, after the attribute
 * one in which {@code DigiCube.init()} registers the items. The placements run in
 * {@link BuildCreativeModeTabContentsEvent}, each time a tab's contents are built, as Fabric's output event runs them.
 */
public final class CreativeTabBinding {

    private CreativeTabBinding() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterEvent.class, event -> event.register(
                Registries.CREATIVE_MODE_TAB, DCCreativeTabEntries.MAIN_ID,
                () -> CreativeModeTab.builder()
                        .title(DCCreativeTabEntries.mainTitle())
                        .icon(DCCreativeTabEntries::mainIcon)
                        .displayItems((parameters, output) -> output.acceptAll(DCCreativeTabEntries.mainStacks()))
                        .build()));
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, CreativeTabBinding::place);
    }

    /**
     * Runs the tab's placements the way Fabric's output event does: on a list of the tab's entries and one of its
     * search entries, each in placement order, then back into each as an ordered set where the first equal stack wins.
     * Fabric's lists hold only enabled stacks; the event's also hold disabled ones, which the tab drops later, so a
     * disabled stack never anchors a placement and is never placed, and the disabled entries stay where they were.
     */
    private static void place(BuildCreativeModeTabContentsEvent event) {
        List<DCCreativeTabEntries.Placement> placements = DCCreativeTabEntries.placements().stream()
                .filter(placement -> placement.tab().equals(event.getTabKey()))
                .toList();
        if (placements.isEmpty()) return;
        FeatureFlagSet flags = event.getFlags();
        List<ItemStack> parent = new ArrayList<>(event.getParentEntries());
        List<ItemStack> search = new ArrayList<>(event.getSearchEntries());
        for (DCCreativeTabEntries.Placement placement : placements) {
            List<ItemStack> stacks = placement.stacks().get().stream()
                    .filter(stack -> stack.getItem().isEnabled(flags))
                    .toList();
            insert(parent, placement.after(), flags, stacks);
            insert(search, placement.after(), flags, stacks);
        }
        replace(event, parent, CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
        replace(event, search, CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY);
    }

    /** Puts {@code stacks} right after the last stack of {@code after}, or at the end when there is none. */
    private static void insert(List<ItemStack> entries, Item after, FeatureFlagSet flags, List<ItemStack> stacks) {
        int index = entries.size();
        if (after != null && after.isEnabled(flags)) {
            for (int i = entries.size() - 1; i >= 0; i--) {
                if (entries.get(i).is(after)) {
                    index = i + 1;
                    break;
                }
            }
        }
        entries.addAll(index, stacks);
    }

    private static void replace(BuildCreativeModeTabContentsEvent event, List<ItemStack> entries,
                                CreativeModeTab.TabVisibility visibility) {
        Set<ItemStack> ordered = ItemStackLinkedSet.createTypeAndComponentsSet();
        ordered.addAll(entries);
        event.removeIf(stack -> true, visibility);
        event.acceptAll(ordered, visibility);
    }
}
