package com.digicube.world;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Flowers a Digimon borrows ({@code FlowerGoal}): it picks one, smells it and plants it back on the very spot. The block in
 * the world never changes. While the flower is in the Digimon's hand the server only shows the spot empty to the players who
 * see the Digimon ({@link #hide}), and sends the block as it really is once the flower is back or the borrowing ends any
 * other way ({@link #show}). So nothing is ever taken, whoever planted the flower, and whatever a player does to the spot
 * meanwhile is what everybody sees afterwards.
 */
public final class BorrowedFlowers {
    private BorrowedFlowers() {}

    /** A small flower one may borrow: no pot, no two-block flower, and no wither rose, which withers whoever smells it. */
    public static boolean small(BlockState state) { return state.is(BlockTags.SMALL_FLOWERS) && !state.is(Blocks.WITHER_ROSE); }

    /** The small flowers within {@code radius} blocks of {@code at} (and {@code rise} up or down), nearest first. */
    public static List<BlockPos> near(ServerLevel level, BlockPos at, int radius, int rise) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-radius, -rise, -radius), at.offset(radius, rise, radius)))
            if (pos.distSqr(new BlockPos(at.getX(), pos.getY(), at.getZ())) <= radius * radius && level.isLoaded(pos) && small(level.getBlockState(pos))) out.add(pos.immutable());
        out.sort(Comparator.comparingDouble(pos -> pos.distSqr(at)));
        return out;
    }

    /**
     * Server: shows {@code player} the spot empty. False while the chunk the flower stands in has not reached them yet: it
     * would bring the flower back with it, so they are asked again later.
     */
    public static boolean hide(ServerPlayer player, BlockPos pos) {
        var chunk = ChunkPos.containing(pos);
        if (!player.getChunkTrackingView().contains(chunk)) return true;
        if (player.connection.chunkSender.isPending(chunk.pack())) return false;
        player.connection.send(new ClientboundBlockUpdatePacket(pos, Blocks.AIR.defaultBlockState()));
        return true;
    }

    /** Server: shows {@code player} the spot as it really is. */
    public static void show(ServerPlayer player, ServerLevel level, BlockPos pos) { player.connection.send(new ClientboundBlockUpdatePacket(level, pos)); }

    /** Server: shows everybody who sees the spot the block as it really is. */
    public static void show(ServerLevel level, BlockPos pos) { level.getChunkSource().blockChanged(pos); }
}
