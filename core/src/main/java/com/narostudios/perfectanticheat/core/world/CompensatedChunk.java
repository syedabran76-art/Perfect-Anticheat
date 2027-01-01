package com.narostudios.perfectanticheat.core.world;

/**
 * Compact per-player replicated chunk covering Minecraft world heights [-64, 319] (24 sections of 16x16x16).
 * Sections are allocated lazily so empty air/void sections consume zero memory.
 */
public final class CompensatedChunk {
    public static final int MIN_Y = -64;
    public static final int MAX_Y = 319;
    public static final int SECTION_COUNT = 24;
    private static final int SECTION_SIZE = 4096;

    private final int chunkX;
    private final int chunkZ;
    private final byte[][] sections = new byte[SECTION_COUNT][];

    public CompensatedChunk(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public int chunkX() {
        return chunkX;
    }

    public int chunkZ() {
        return chunkZ;
    }

    public BlockCategory getBlock(int localX, int y, int localZ) {
        if (y < MIN_Y || y > MAX_Y || localX < 0 || localX >= 16 || localZ < 0 || localZ >= 16) {
            return BlockCategory.AIR;
        }
        int sectionIdx = (y - MIN_Y) >> 4;
        byte[] section = sections[sectionIdx];
        if (section == null) {
            return BlockCategory.AIR;
        }
        int idx = ((y & 15) << 8) | (localZ << 4) | localX;
        return BlockCategory.fromId(section[idx]);
    }

    public void setBlock(int localX, int y, int localZ, BlockCategory category) {
        if (y < MIN_Y || y > MAX_Y || localX < 0 || localX >= 16 || localZ < 0 || localZ >= 16) {
            return;
        }
        int sectionIdx = (y - MIN_Y) >> 4;
        byte[] section = sections[sectionIdx];
        if (section == null) {
            if (category == BlockCategory.AIR) {
                return;
            }
            section = new byte[SECTION_SIZE];
            sections[sectionIdx] = section;
        }
        int idx = ((y & 15) << 8) | (localZ << 4) | localX;
        section[idx] = category.id();
    }
}
