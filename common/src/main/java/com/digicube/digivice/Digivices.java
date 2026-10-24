package com.digicube.digivice;

import com.digicube.registry.DCItems;
import com.digicube.platform.Services;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;

/** Binding, legacy adoption and duplicate rejection run only on the server. */
public final class Digivices {
    private static final String OWNER = "digicube_owner", TOKEN = "digicube_device";
    private Digivices() {}

    public static UUID owner(ItemStack stack) { return uuid(stack, OWNER); }
    public static UUID token(ItemStack stack) { return uuid(stack, TOKEN); }
    private static UUID uuid(ItemStack stack, String key) {
        String value = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr(key, "");
        if (value.isEmpty()) return null;
        try { return UUID.fromString(value); } catch (IllegalArgumentException e) { return null; }
    }
    static void bind(ItemStack stack, UUID owner, UUID token) {
        stack.setCount(1);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString(OWNER, owner.toString()); tag.putString(TOKEN, token.toString());
        });
    }
    public static ItemStack issue(MinecraftServer server, UUID owner) {
        var data = DigiviceSavedData.get(server);
        if (data.device(owner) != null) return ItemStack.EMPTY;
        UUID token = UUID.randomUUID();
        data.put(new DigiviceSavedData.Device(owner, token, Optional.empty()));
        ItemStack stack = new ItemStack(DCItems.DIGIVICE);
        bind(stack, owner, token);
        return stack;
    }
    /** First encountered legacy/unbound item becomes the device; later extras cannot create another. */
    public static boolean adopt(MinecraftServer server, ItemStack stack, UUID player) {
        if (owner(stack) != null) return true;
        var data = DigiviceSavedData.get(server);
        if (data.device(player) != null) return false;
        UUID token = UUID.randomUUID();
        data.put(new DigiviceSavedData.Device(player, token, Optional.empty()));
        bind(stack, player, token);
        return true;
    }
    public static boolean usable(ServerPlayer player, ItemStack stack) {
        if (!stack.is(DCItems.DIGIVICE) || !player.getUUID().equals(owner(stack))) return false;
        var device = DigiviceSavedData.get(player.level().getServer()).device(player.getUUID());
        return device != null && device.token().equals(token(stack)) && device.drop().isEmpty();
    }
    /**
     * The device is with its owner: in the inventory or on the menu cursor (moving between slots). The creative
     * inventory keeps its cursor on the client, which reports a Digivice held there ({@link DigiviceCursorPayload}).
     */
    public static boolean hasDevice(ServerPlayer player) {
        if (player.getInventory().contains(stack -> usable(player, stack)) || usable(player, player.containerMenu.getCarried())) return true;
        if (!player.isCreative()) return false;
        var data = DigiviceSavedData.get(player.level().getServer());
        var device = data.device(player.getUUID());
        return device != null && device.drop().isEmpty() && device.token().equals(data.creativeCursor(player.getUUID()));
    }
    /** Whether this player was ever handed a device in this world. */
    public static boolean tracked(ServerPlayer player) {
        return DigiviceSavedData.get(player.level().getServer()).device(player.getUUID()) != null;
    }

    /**
     * Revokes the owner's current credential wherever that copy is (a container, the ground, an unloaded chunk) and
     * returns the new one. Loaded drops vanish at once; any other old copy is rejected on its next encounter.
     */
    static UUID revoke(MinecraftServer server, UUID owner) {
        var data = DigiviceSavedData.get(server);
        var previous = data.device(owner);
        if (previous != null) previous.drop().ifPresent(drop -> removeSignal(server, drop));
        UUID credential = UUID.randomUUID();
        data.put(new DigiviceSavedData.Device(owner, credential, Optional.empty()));
        for (var level : server.getAllLevels()) for (var entity : level.getAllEntities()) {
            if (entity instanceof DroppedDigivice drop && owner.equals(owner(drop.stack()))) drop.discard();
        }
        return credential;
    }

    /** Operator /give is a replacement, never an additional device. Validate input before calling. */
    public static void replace(ServerPlayer player, ItemStack requested) {
        UUID credential = revoke(player.level().getServer(), player.getUUID());
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (stack.is(DCItems.DIGIVICE) && (owner(stack) == null || player.getUUID().equals(owner(stack))))
                player.getInventory().setItem(i, ItemStack.EMPTY);
        }
        var carried = player.containerMenu.getCarried();
        if (carried.is(DCItems.DIGIVICE) && (owner(carried) == null || player.getUUID().equals(owner(carried))))
            player.containerMenu.setCarried(ItemStack.EMPTY);
        ItemStack fresh = requested.copyWithCount(1);
        bind(fresh, player.getUUID(), credential);
        // Preserve every other item. With no free slot, safely put the new device at the recipient's feet.
        if (player.getInventory().getFreeSlot() < 0 || !player.getInventory().add(fresh)) player.drop(fresh, false);
        player.containerMenu.broadcastChanges();
    }

    static void removeSignal(MinecraftServer server, DigiviceSavedData.Drop drop) {
        var payload = new DigiviceRemovedPayload(drop.entity());
        for (var viewer : server.getPlayerList().getPlayers()) Services.PLATFORM.sendToPlayer(viewer, payload);
    }

    /** Snapshot before vanilla can delete Curse of Vanishing stacks. A cancelled death has no side effect. */
    public static void beforeDeath(ServerPlayer player) {
        if (player.level().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) return;
        for (int i=0;i<player.getInventory().getContainerSize();i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (usable(player, stack)) { DigiviceSavedData.get(player.level().getServer()).beforeDeath(player.getUUID(), stack); return; }
        }
        ItemStack cursor = player.containerMenu.getCarried();
        if (usable(player,cursor)) DigiviceSavedData.get(player.level().getServer()).beforeDeath(player.getUUID(),cursor);
    }
    /** Normal deaths leave a protected drop; keepInventory retains the device along with other items. */
    public static void afterDeath(ServerPlayer player) {
        var data = DigiviceSavedData.get(player.level().getServer());
        ItemStack snapshot = data.takeDeath(player.getUUID());
        if (player.level().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) return;
        // Direct die() callers may bypass the normal lethal-damage event, but retained inventory is still recoverable.
        if (snapshot == null) { beforeDeath(player); snapshot = data.takeDeath(player.getUUID()); }
        if (snapshot == null) return;
        var d = data.device(player.getUUID());
        if (d == null || !d.token().equals(token(snapshot)) || d.drop().isPresent()) return;
        for (int i=0;i<player.getInventory().getContainerSize();i++) {
            var stack = player.getInventory().getItem(i);
            if (usable(player,stack)) player.getInventory().setItem(i,ItemStack.EMPTY);
        }
        if (usable(player,player.containerMenu.getCarried())) player.containerMenu.setCarried(ItemStack.EMPTY);
        player.drop(snapshot, true);
    }
    /** The loader's hook before any living entity dies (the death may still be cancelled): only a player has a device. */
    public static void beforeLivingDeath(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) beforeDeath(player);
    }
    /** The loader's hook after any living entity died. */
    public static void afterLivingDeath(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) afterDeath(player);
    }

    /**
     * The end of every server tick: snapshots of deaths that never came are dropped, {@link DigiviceStorage} ticks, every
     * player is reconciled, and the locator goes to each player whose client has its channel, at once when a device's
     * record changed and otherwise every 10 ticks.
     */
    public static void tick(MinecraftServer server) {
        DigiviceSavedData.get(server).clearDeaths();
        DigiviceStorage.tick(server);
        for (var player : server.getPlayerList().getPlayers()) reconcile(player);
        boolean changed = DigiviceSavedData.get(server).takeLocatorChanges();
        for (var player : server.getPlayerList().getPlayers()) {
            if ((!changed && server.getTickCount() % 10 != 0) || !Services.PLATFORM.canSend(player, DigiviceLocatorPayload.TYPE)) continue;
            Services.PLATFORM.sendToPlayer(player, locatorSnapshot(player));
        }
    }
    /**
     * The drops this player's locator shows in their dimension: their own device wherever it is, and others' within 512
     * blocks, nearest first, at most {@link DigiviceLocatorPayload#MAX_MARKERS}.
     */
    public static DigiviceLocatorPayload locatorSnapshot(ServerPlayer player) {
        var dimension = player.level().dimension().identifier();
        var markers = DigiviceSavedData.get(player.level().getServer()).devices().stream()
                .filter(d -> d.drop().isPresent() && d.drop().get().dimension().equals(dimension))
                .filter(d -> d.owner().equals(player.getUUID()) || d.drop().get().position().distanceToSqr(player.position()) < 512 * 512)
                // Reserve the first slot for the owner's direction marker, including beyond beam range.
                .sorted(java.util.Comparator.<DigiviceSavedData.Device>comparingInt(d -> d.owner().equals(player.getUUID()) ? 0 : 1)
                        .thenComparingDouble(d -> d.drop().get().position().distanceToSqr(player.position())))
                .limit(DigiviceLocatorPayload.MAX_MARKERS)
                .map(d -> { var drop = d.drop().orElseThrow(); return new DigiviceLocatorPayload.Marker(
                        drop.entity(), drop.position(), drop.beaconAt(), d.owner().equals(player.getUUID())); }).toList();
        return new DigiviceLocatorPayload(dimension, markers);
    }
    /** A player left: a Digivice they held on the creative cursor no longer counts as with them. */
    public static void disconnect(MinecraftServer server, ServerPlayer player) {
        DigiviceSavedData.get(server).creativeCursor(player.getUUID(), null);
    }

    /**
     * Includes the menu cursor: foreign devices taken out of containers return to the world, never rebound. A new,
     * unbound Digivice (the creative tab, a command) becomes the player's device when theirs is not with them, so
     * clearing an inventory never leaves a player without one; the old copy is revoked wherever it is.
     */
    public static void reconcile(ServerPlayer player) {
        var server = player.level().getServer();
        var data = DigiviceSavedData.get(server);
        boolean holding = hasDevice(player);
        var seen = new HashSet<UUID>();
        // Visit the actual inventory first. Menu slots may reference exactly these same stack objects.
        var stacks = new java.util.ArrayList<ItemStack>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) stacks.add(player.getInventory().getItem(i));
        stacks.add(player.containerMenu.getCarried());
        var visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<ItemStack, Boolean>());
        boolean changed = false;
        for (ItemStack stack : stacks) {
            if (!stack.is(DCItems.DIGIVICE) || !visited.add(stack)) continue;
            if (owner(stack) == null) {
                if (data.device(player.getUUID()) == null) adopt(server, stack, player.getUUID());
                else if (!holding) bind(stack, player.getUUID(), revoke(server, player.getUUID()));
                else { stack.setCount(0); changed = true; continue; }
                holding = true;
                changed = true;
            }
            UUID owner = owner(stack);
            var d = data.device(owner);
            if (d == null || !d.token().equals(token(stack)) || d.drop().isPresent() || !seen.add(owner)) {
                stack.setCount(0); changed = true; continue;
            }
            if (!player.getUUID().equals(owner)) {
                ItemStack returned = stack.copyWithCount(1);
                stack.setCount(0);
                player.drop(returned, false);
                changed = true;
            } else {
                if (stack.getCount() != 1) { stack.setCount(1); changed = true; }
                // A device later lost (a destroyed chest, a cleared inventory) is summoned back as it was last seen,
                // and one put away is searched for around here.
                data.rememberStack(owner, stack);
                data.see(owner, player.level().dimension().identifier(), player.position());
            }
        }
        if (inspectOpenContainer(player, data)) changed = true;
        if (changed) player.containerMenu.broadcastChanges();
    }
    /**
     * The container a player has open: a revoked copy in it (recalled or replaced since it was put there) is gone the
     * moment anyone looks, and a live device in it is remembered as seen here, so a chip searches the right place.
     */
    private static boolean inspectOpenContainer(ServerPlayer player, DigiviceSavedData data) {
        var menu = player.containerMenu;
        if (menu == player.inventoryMenu) return false;
        boolean changed = false;
        for (var slot : menu.slots) {
            if (slot.container instanceof net.minecraft.world.entity.player.Inventory) continue;
            var stack = slot.getItem();
            UUID owner = stack.is(DCItems.DIGIVICE) ? owner(stack) : null;
            if (owner == null) continue;
            var d = data.device(owner);
            if (d == null || !d.token().equals(token(stack)) || d.drop().isPresent()) {
                slot.set(ItemStack.EMPTY);
                changed = true;
            } else data.see(owner, player.level().dimension().identifier(), player.position());
        }
        return changed;
    }

    /** Fabric's allow-load hook handles Q, death, containers, commands and saved vanilla legacy drops. */
    public static boolean allowLoad(Entity entity, ServerLevel level) {
        if (entity instanceof DroppedDigivice drop) return claimDrop(drop, level);
        if (!(entity instanceof ItemEntity item) || !item.getItem().is(DCItems.DIGIVICE)) return true;
        ItemStack stack = item.getItem().copyWithCount(1);
        if (owner(stack) == null && item.getOwner() instanceof ServerPlayer player
                && !adopt(level.getServer(), stack, player.getUUID())) return false;
        DroppedDigivice drop = new DroppedDigivice(level, stack, item.position(), item.getDeltaMovement());
        level.addFreshEntity(drop);
        return false;
    }
    private static boolean claimDrop(DroppedDigivice drop, ServerLevel level) {
        UUID owner = owner(drop.stack());
        if (owner == null) return true; // pre-binding legacy world item, claimed on first eligible pickup
        var data = DigiviceSavedData.get(level.getServer());
        var d = data.device(owner);
        if (d == null || !d.token().equals(token(drop.stack()))) return false;
        if (d.drop().isPresent() && !d.drop().get().entity().equals(drop.getUUID())) return false;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
        if (d.drop().isEmpty() && player != null && hasDevice(player)) return false;
        remember(drop, level);
        return true;
    }
    public static void remember(DroppedDigivice drop, ServerLevel level) {
        UUID owner = owner(drop.stack());
        if (owner == null) return;
        var data = DigiviceSavedData.get(level.getServer());
        var d = data.device(owner);
        if (d == null || !d.token().equals(token(drop.stack()))) return;
        data.rememberStack(owner, drop.stack());
        data.put(new DigiviceSavedData.Device(owner, d.token(), Optional.of(
                new DigiviceSavedData.Drop(drop.getUUID(), level.dimension().identifier(), drop.position(), drop.beaconAt()))));
    }
    public static boolean pickup(DroppedDigivice drop, ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player.getInventory().getFreeSlot() < 0) return false;
        var server = player.level().getServer();
        var stack = drop.stack();
        if (!adopt(server, stack, player.getUUID()) || !player.getUUID().equals(owner(stack))) return false;
        var data = DigiviceSavedData.get(server);
        var d = data.device(player.getUUID());
        if (d == null || !d.token().equals(token(stack)) || hasDevice(player)
                || d.drop().isPresent() && !d.drop().get().entity().equals(drop.getUUID())) return false;
        ItemStack taken = stack.copyWithCount(1);
        // Rotate the credential on every pickup, invalidating previously copied/stashed stacks.
        UUID next = UUID.randomUUID();
        bind(taken, player.getUUID(), next);
        if (!player.getInventory().add(taken)) return false;
        data.put(new DigiviceSavedData.Device(player.getUUID(), next, Optional.empty()));
        d.drop().ifPresent(address -> removeSignal(server, address));
        player.containerMenu.broadcastChanges();
        return true;
    }
}
