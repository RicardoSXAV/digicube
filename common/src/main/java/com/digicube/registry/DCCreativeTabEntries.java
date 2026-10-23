package com.digicube.registry;

import com.digicube.Constants;
import com.digicube.digimon.DigimonFamilies;
import com.digicube.scan.DigitamaItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * What DigiCube shows in Creative mode: its own tab (id, title, icon and stacks in order) and the stacks it places in
 * vanilla's category tabs, each after the vanilla item it follows. A new player-facing item gets its entries here.
 * Each loader only registers the tab and runs the placements through its own Creative tab API. Stacks are built anew
 * each time a tab's contents are, after the species catalog has loaded.
 */
public final class DCCreativeTabEntries {

    /** The DigiCube tab's registry id. */
    public static final Identifier MAIN_ID = Constants.id("main");

    /**
     * Stacks placed in the vanilla category tab {@code tab}: right after the tab's last stack of {@code after}, or at
     * the tab's end when {@code after} is null.
     */
    public record Placement(ResourceKey<CreativeModeTab> tab, Item after, Supplier<List<ItemStack>> stacks) {}

    private DCCreativeTabEntries() {}

    /** The DigiCube tab's title, {@code creative_tab.digicube.main}. */
    public static Component mainTitle() {
        return Component.translatable("creative_tab.digicube.main");
    }

    /** The DigiCube tab's icon: the Digivice. */
    public static ItemStack mainIcon() {
        return new ItemStack(DCItems.DIGIVICE);
    }

    /** The DigiCube tab's stacks, in order. */
    public static List<ItemStack> mainStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        stacks.add(new ItemStack(DCItems.DIGIVICE));
        stacks.add(new ItemStack(DCItems.RECALL_CHIP));
        // One Digitama of each family, in the order the SCAN page shows them.
        stacks.addAll(digitamas());
        stacks.add(new ItemStack(DCItems.DIGIMEAT));
        return stacks;
    }

    /** DigiCube's entries in vanilla's category tabs. */
    public static List<Placement> placements() {
        return List.of(
                new Placement(vanilla("tools_and_utilities"), Items.COMPASS,
                        () -> List.of(new ItemStack(DCItems.DIGIVICE), new ItemStack(DCItems.RECALL_CHIP))),
                // A Digitama hatches into a Digimon: beside the spawn eggs.
                new Placement(vanilla("spawn_eggs"), null, DCCreativeTabEntries::digitamas),
                // Digimeat eats like cooked chicken: beside it.
                new Placement(vanilla("food_and_drinks"), Items.COOKED_CHICKEN,
                        () -> List.of(new ItemStack(DCItems.DIGIMEAT))));
    }

    /** One Digitama of each family, in {@link DigimonFamilies#all()} order. */
    private static List<ItemStack> digitamas() {
        return DigimonFamilies.all().stream().map(DigitamaItem::of).toList();
    }

    /** A vanilla tab's key, made as vanilla makes it: {@code CreativeModeTabs} keeps its keys private here. */
    private static ResourceKey<CreativeModeTab> vanilla(String path) {
        return ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace(path));
    }
}
