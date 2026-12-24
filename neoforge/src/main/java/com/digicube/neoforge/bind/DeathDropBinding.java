package com.digicube.neoforge.bind;

import com.digicube.digivice.Digivices;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * A dead player's own Digivice, thrown ahead of them by {@link Digivices#afterDeath} as on Fabric, not scattered with
 * the rest of the inventory.
 *
 * <p>Vanilla puts each stack in the world while its slot still holds it, so the shared claim refuses that copy (the
 * device is still with its owner) and {@code afterDeath} throws the snapshot along the player's look. NeoForge collects
 * the drops and adds them once the inventory is empty, when the claim would accept the scattered copy. Taking it out of
 * the collected drops first, before any other listener sees them, leaves the drop to {@code afterDeath} again. It needs
 * {@link EntityEventBinding} to run that hook: without it nothing would throw the device. With {@code keepInventory}
 * on, {@code afterDeath} throws nothing, so a device another mod drops anyway stays among the drops.
 */
public final class DeathDropBinding {

    private DeathDropBinding() {}

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LivingDropsEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !player.level().getGameRules().get(GameRules.KEEP_INVENTORY))
                event.getDrops().removeIf(drop -> Digivices.usable(player, drop.getItem()));
        });
    }
}
