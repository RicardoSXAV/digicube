package com.digicube.neoforge.bind;

import com.digicube.party.PartyNetworking;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.IEventBus;

/**
 * Fabric API {@code event.player} on NeoForge: a player using an item, a block or an entity.
 *
 * <p>The three callbacks run where Fabric API runs {@code UseItemCallback}, {@code UseBlockCallback} and
 * {@code UseEntityCallback}, on both sides, from the mixins {@code MixinServerPlayerGameModeUse},
 * {@code MixinServerGamePacketListenerImplUse}, {@code client.MixinMultiPlayerGameModeUse} and
 * {@code client.MixinMinecraftUse}; an answer other than {@code PASS} ends the use with it, as Fabric's does.
 * NeoForge's {@code PlayerInteractEvent}s fire later: {@code RightClickItem} behind vanilla's spectator and cooldown
 * checks, so a Digivice still arriving from a recall would answer {@code PASS} instead of {@code FAIL}, and on the
 * client inside the use packet's prediction, which sends the packet whatever the answer; {@code EntityInteract}
 * after the interaction packet is sent and before its criteria and swing, which Fabric's answer skips.
 */
public final class EventPlayerBinding {

    private EventPlayerBinding() {}

    /** Registers nothing: the use mixins are the subscriptions, and they call the three callbacks below. */
    public static void init(IEventBus modBus) {
    }

    /** {@code UseItemCallback}: at the head of the server's item use, and on the client after its spectator check. */
    public static InteractionResult useItem(Player player, Level level, InteractionHand hand) {
        return PartyNetworking.use(player, hand);
    }

    /** {@code UseBlockCallback}: at the head of the server's block use, and on the client before its prediction. */
    public static InteractionResult useBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        return PartyNetworking.use(player, hand);
    }

    /** {@code UseEntityCallback}: before the server handles an interaction packet, and before the client sends one. */
    public static InteractionResult useEntity(Player player, Level level, InteractionHand hand, Entity entity,
                                              EntityHitResult hit) {
        return PartyNetworking.use(player, hand);
    }
}
