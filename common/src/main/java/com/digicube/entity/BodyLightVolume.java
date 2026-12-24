package com.digicube.entity;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.lighting.LightEngine;

import java.util.Arrays;

/** Local visibility for a moving light. Never writes to chunks or the level's light engine. */
public final class BodyLightVolume {
    public static final int SIDE = 32;
    public static final int SIZE = SIDE * SIDE * SIDE;
    private static final int CENTER = 15;
    private static final int STRIDE = SIDE * SIDE;
    private static final Direction[] DIRECTIONS = Direction.values();
    private final byte[] cells = new byte[SIZE];
    private final byte[] vertices = new byte[SIZE];
    private BlockPos origin;
    private int strength;

    public BlockPos origin() { return origin; }
    public byte[] vertices() { return vertices; }

    public boolean matches(BlockPos source, int emission) {
        return origin != null && strength == emission && index(source) == CENTER * (1 + SIDE + STRIDE);
    }

    /** X and Z share one texture row. The outer cells pad all six neighbours of the flood. */
    private int index(BlockPos at) {
        int x = at.getX() - origin.getX(), y = at.getY() - origin.getY(), z = at.getZ() - origin.getZ();
        if ((x | y | z) < 0 || (x | y | z) >= SIDE) return -1;
        return x + z * SIDE + y * STRIDE;
    }

    public int cell(BlockPos at) {
        int i = index(at);
        return i < 0 ? 0 : cells[i];
    }

    float limit(BlockPos at) {
        int i = index(at);
        return i < 0 ? 0 : Byte.toUnsignedInt(vertices[i]) / 17f;
    }

    /** Reuse one set of queues and block samples for every source on a level. */
    public static final class Builder {
        private final BlockState[] blocks = new BlockState[SIZE];
        private final IntArrayList[] pending = new IntArrayList[16];
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        public Builder() {
            Arrays.setAll(pending, i -> new IntArrayList());
        }

        public int build(BodyLightVolume field, ChunkSource chunks, BlockPos source, int emission) {
            field.origin = source.offset(-CENTER, -CENTER, -CENTER);
            field.strength = Math.min(15, emission);
            Arrays.fill(field.cells, (byte) 0);
            Arrays.fill(field.vertices, (byte) 0);
            Arrays.fill(blocks, null);
            int start = field.index(source);
            field.cells[start] = (byte) field.strength;
            pending[field.strength].add(start);
            int count = 0;
            for (int value = field.strength; value > 0; value--) {
                var queue = pending[value];
                for (int n = 0; n < queue.size(); n++) {
                    int i = queue.getInt(n);
                    if (field.cells[i] != value) continue;
                    count++;
                    // Strongest adjacent air cell first. A wall's far face cannot see its near side.
                    for (int y = 0; y <= STRIDE; y += STRIDE) for (int z = 0; z <= SIDE; z += SIDE) {
                        int v = i + y + z;
                        if (field.vertices[v] == 0) field.vertices[v] = (byte) (17 * value);
                        if (field.vertices[v + 1] == 0) field.vertices[v + 1] = (byte) (17 * value);
                    }
                    if (value == 1) continue;
                    BlockState from = block(chunks, field.origin, i);
                    for (var direction : DIRECTIONS) {
                        int next = i + direction.getStepX() + SIDE * direction.getStepZ() + STRIDE * direction.getStepY();
                        if (field.cells[next] >= value - 1) continue;
                        BlockState to = block(chunks, field.origin, next);
                        int cost = LightEngine.getLightDampeningInto(from, to, direction, Math.max(1, to.getLightDampening()));
                        int light = value - cost;
                        if (light <= field.cells[next]) continue;
                        field.cells[next] = (byte) light;
                        pending[light].add(next);
                    }
                }
                queue.clear();
            }
            return count;
        }

        private BlockState block(ChunkSource chunks, BlockPos origin, int i) {
            if (blocks[i] != null) return blocks[i];
            cursor.set(origin.getX() + i % SIDE, origin.getY() + i / STRIDE, origin.getZ() + i / SIDE % SIDE);
            var chunk = chunks.getChunkNow(cursor.getX() >> 4, cursor.getZ() >> 4);
            return blocks[i] = chunk == null ? Blocks.BEDROCK.defaultBlockState() : chunk.getBlockState(cursor);
        }
    }
}
