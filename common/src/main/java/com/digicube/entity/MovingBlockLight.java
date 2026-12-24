package com.digicube.entity;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.lighting.LevelLightEngine;

/** Temporary sources belonging to one block light engine. Only the displayed level supplies them in play. */
public final class MovingBlockLight {
    public interface Access {
        MovingBlockLight digicube$lights();
    }

    private Long2IntOpenHashMap current = new Long2IntOpenHashMap();
    private Long2IntOpenHashMap next = new Long2IntOpenHashMap();

    public static MovingBlockLight of(LevelLightEngine engine) {
        return ((Access) engine.getLayerListener(LightLayer.BLOCK)).digicube$lights();
    }

    public int emission(long at, int block) {
        return current.isEmpty() ? block : Math.max(block, current.get(at));
    }

    public void add(BlockPos at, int strength) {
        long key = at.asLong();
        next.put(key, Math.max(next.get(key), Math.min(15, strength)));
    }

    /** Swap before checking nodes so a moving source is already visible when the old light recedes. */
    public void apply(LevelLightEngine engine) {
        if (current.isEmpty() && next.isEmpty()) return;
        var old = current;
        current = next;
        next = old;
        var layer = engine.getLayerListener(LightLayer.BLOCK);
        for (long key : old.keySet()) {
            if (!current.containsKey(key)) layer.checkBlock(BlockPos.of(key));
        }
        for (long key : current.keySet()) {
            var pos = BlockPos.of(key);
            // A chunk light packet can replace the section even while the source stands still.
            if (old.get(key) != current.get(key) || layer.getLightValue(pos) < current.get(key)) layer.checkBlock(pos);
        }
        old.clear();
    }
}
