package com.digicube.client;

import net.minecraft.resources.Identifier;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Where each loader placed DigiCube's HUD elements, as it placed them. Vanilla keeps no list of HUD layers, so a
 * loader's HUD helper records every placement here and the client dump reads it back. Anchors are named here, not by
 * a loader's id: the loaders name vanilla's layers differently (Fabric's {@code mount_health} is NeoForge's
 * {@code vehicle_health}), and each helper maps an {@link Anchor} to its own.
 */
public final class HudPlacements {

    /** The vanilla HUD layers DigiCube places its elements against. */
    public enum Anchor { CROSSHAIR, HOTBAR, MISC_OVERLAYS, MOUNT_HEALTH }

    /** One HUD element: {@code how} it went in ({@code after} or {@code replace}) relative to {@code anchor}. */
    public record Placement(String id, String how, Anchor anchor) {}

    private static final List<Placement> PLACED = new CopyOnWriteArrayList<>();

    private HudPlacements() {}

    /** An element drawn right after {@code anchor}. */
    public static void after(Anchor anchor, Identifier id) {
        PLACED.add(new Placement(id.toString(), "after", anchor));
    }

    /** An element that takes {@code anchor}'s place under the vanilla layer's own id. */
    public static void replacing(Anchor anchor) {
        PLACED.add(new Placement("vanilla", "replace", anchor));
    }

    /** Every placement, by anchor, then how, then id. */
    public static List<Placement> all() {
        return PLACED.stream().sorted(Comparator.comparing(Placement::anchor).thenComparing(Placement::how)
                .thenComparing(Placement::id)).toList();
    }
}
