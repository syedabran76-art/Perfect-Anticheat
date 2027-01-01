package com.narostudios.perfectanticheat.core.world;

import com.narostudios.perfectanticheat.api.CollisionContext;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-player latency-aware replicated world model.
 * Tracks only chunks and block updates delivered to the player, bounded to MAX_CHUNKS with LRU eviction.
 * When any sampled corner lies in an unloaded chunk, {@link WorldSample#incomplete()} is true so checks
 * never punish on missing replicated world state.
 */
public final class CompensatedWorld {
    public static final int MAX_CHUNKS = 256;

    public record WorldSample(
            CollisionContext collision,
            boolean inWater,
            boolean inLava,
            boolean onClimbable,
            boolean onIce,
            boolean onBlueIce,
            boolean onSlime,
            boolean nearPiston,
            boolean onBed,
            boolean incomplete
    ) {
        public static final WorldSample INCOMPLETE = new WorldSample(
                CollisionContext.NONE, false, false, false, false, false, false, false, false, true
        );
    }

    private final Map<Long, CompensatedChunk> chunks = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, CompensatedChunk> eldest) {
            return size() > MAX_CHUNKS;
        }
    };

    private volatile String worldName = "";

    private static long chunkKey(int chunkX, int chunkZ) {
        return (((long) chunkX) << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    public synchronized void clearWorld(String newWorldName) {
        chunks.clear();
        this.worldName = newWorldName == null ? "" : newWorldName;
    }

    public String worldName() {
        return worldName;
    }

    public synchronized int loadedChunkCount() {
        return chunks.size();
    }

    public synchronized boolean isChunkLoaded(int chunkX, int chunkZ) {
        return chunks.containsKey(chunkKey(chunkX, chunkZ));
    }

    public synchronized CompensatedChunk loadChunk(int chunkX, int chunkZ) {
        long key = chunkKey(chunkX, chunkZ);
        return chunks.computeIfAbsent(key, k -> new CompensatedChunk(chunkX, chunkZ));
    }

    public synchronized void unloadChunk(int chunkX, int chunkZ) {
        chunks.remove(chunkKey(chunkX, chunkZ));
    }

    public synchronized void setBlock(int x, int y, int z, BlockCategory category) {
        CompensatedChunk chunk = chunks.get(chunkKey(x >> 4, z >> 4));
        if (chunk == null) {
            return;
        }
        chunk.setBlock(x & 15, y, z & 15, category == null ? BlockCategory.AIR : category);
    }

    public synchronized void applyMultiBlockChange(int[] xs, int[] ys, int[] zs, BlockCategory[] categories) {
        if (xs == null || ys == null || zs == null || categories == null) {
            return;
        }
        int len = Math.min(Math.min(xs.length, ys.length), Math.min(zs.length, categories.length));
        for (int i = 0; i < len; i++) {
            setBlock(xs[i], ys[i], zs[i], categories[i]);
        }
    }

    public synchronized void predictClientBlockChange(int x, int y, int z, BlockCategory category) {
        setBlock(x, y, z, category);
    }

    public synchronized BlockCategory getBlock(int x, int y, int z) {
        CompensatedChunk chunk = chunks.get(chunkKey(x >> 4, z >> 4));
        if (chunk == null) {
            return BlockCategory.AIR;
        }
        return chunk.getBlock(x & 15, y, z & 15);
    }

    /**
     * Samples the player's bounding box against the replicated chunks.
     * Returns {@link WorldSample#INCOMPLETE} if any corner's chunk is not loaded for this player.
     */
    public synchronized WorldSample sampleCollision(double x, double y, double z, double halfWidth, double height) {
        int minX = (int) Math.floor(x - halfWidth);
        int maxX = (int) Math.floor(x + halfWidth);
        int minZ = (int) Math.floor(z - halfWidth);
        int maxZ = (int) Math.floor(z + halfWidth);

        for (int cx = minX >> 4; cx <= (maxX >> 4); cx++) {
            for (int cz = minZ >> 4; cz <= (maxZ >> 4); cz++) {
                if (!isChunkLoaded(cx, cz)) {
                    return WorldSample.INCOMPLETE;
                }
            }
        }

        int feetY = (int) Math.floor(y);
        int belowY = (int) Math.floor(y - 0.15);
        int bodyMidY = (int) Math.floor(y + height * 0.5);
        int headY = (int) Math.floor(y + height + 0.05);

        boolean groundSupported = false;
        boolean headBlocked = false;
        boolean horizontallyCollided = false;
        boolean onHoney = false;
        boolean inCobweb = false;
        boolean onSoulSand = false;
        boolean inWater = false;
        boolean inLava = false;
        boolean onClimbable = false;
        boolean onIce = false;
        boolean onBlueIce = false;
        boolean onSlime = false;
        boolean nearPiston = false;
        boolean onBed = false;

        for (int bx = minX; bx <= maxX; bx++) {
            for (int bz = minZ; bz <= maxZ; bz++) {
                BlockCategory below = getBlock(bx, belowY, bz);
                if (below.isSolid()) {
                    groundSupported = true;
                }
                if (below == BlockCategory.SLIME) onSlime = true;
                if (below == BlockCategory.HONEY) onHoney = true;
                if (below == BlockCategory.ICE) onIce = true;
                if (below == BlockCategory.BLUE_ICE) {
                    onIce = true;
                    onBlueIce = true;
                }
                if (below == BlockCategory.SOUL_SAND) onSoulSand = true;
                if (below == BlockCategory.PISTON) nearPiston = true;
                if (below == BlockCategory.BED) onBed = true;

                BlockCategory feet = getBlock(bx, feetY, bz);
                BlockCategory mid = getBlock(bx, bodyMidY, bz);
                BlockCategory head = getBlock(bx, headY, bz);

                if (feet == BlockCategory.WATER || mid == BlockCategory.WATER) inWater = true;
                if (feet == BlockCategory.LAVA || mid == BlockCategory.LAVA) inLava = true;
                if (feet == BlockCategory.CLIMBABLE || mid == BlockCategory.CLIMBABLE) onClimbable = true;
                if (feet == BlockCategory.COBWEB || mid == BlockCategory.COBWEB) inCobweb = true;
                if (feet == BlockCategory.HONEY || mid == BlockCategory.HONEY) onHoney = true;
                if (feet == BlockCategory.PISTON || mid == BlockCategory.PISTON) nearPiston = true;
                if (head.isSolid()) headBlocked = true;
                if (mid.isSolid()) horizontallyCollided = true;
            }
        }

        CollisionContext collision = new CollisionContext(
                groundSupported, headBlocked, horizontallyCollided, onHoney, inCobweb, onSoulSand
        );
        return new WorldSample(
                collision, inWater, inLava, onClimbable, onIce, onBlueIce, onSlime, nearPiston, onBed, false
        );
    }
}
