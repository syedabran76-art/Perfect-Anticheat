package com.narostudios.perfectanticheat.core.world;

/**
 * Compact block classification stored per block inside {@link CompensatedChunk}.
 * Uses ordinal byte IDs (0-12) so a 16x16x16 chunk section takes 4 KiB.
 */
public enum BlockCategory {
    AIR((byte) 0, false, 0.6),
    SOLID((byte) 1, true, 0.6),
    SLIME((byte) 2, true, 0.8),
    HONEY((byte) 3, true, 0.8),
    ICE((byte) 4, true, 0.98),
    BLUE_ICE((byte) 5, true, 0.989),
    CLIMBABLE((byte) 6, false, 0.6),
    WATER((byte) 7, false, 0.6),
    LAVA((byte) 8, false, 0.6),
    COBWEB((byte) 9, false, 0.6),
    SOUL_SAND((byte) 10, true, 0.6),
    PISTON((byte) 11, true, 0.6),
    BED((byte) 12, true, 0.6);

    private static final BlockCategory[] BY_ID = values();

    private final byte id;
    private final boolean solid;
    private final double defaultFriction;

    BlockCategory(byte id, boolean solid, double defaultFriction) {
        this.id = id;
        this.solid = solid;
        this.defaultFriction = defaultFriction;
    }

    public byte id() {
        return id;
    }

    public boolean isSolid() {
        return solid;
    }

    public double friction(int protocolVersion) {
        if (this == BLUE_ICE && protocolVersion > 0 && protocolVersion < 393) {
            return 0.98;
        }
        return defaultFriction;
    }

    public static BlockCategory fromId(byte id) {
        int idx = id & 0xFF;
        return idx < BY_ID.length ? BY_ID[idx] : AIR;
    }

    public static BlockCategory fromMaterialName(String materialName) {
        if (materialName == null || materialName.isEmpty()) {
            return AIR;
        }
        String name = materialName.toUpperCase(java.util.Locale.ROOT);
        if (name.equals("AIR") || name.equals("CAVE_AIR") || name.equals("VOID_AIR")) {
            return AIR;
        }
        if (name.contains("SLIME")) {
            return SLIME;
        }
        if (name.contains("HONEY")) {
            return HONEY;
        }
        if (name.equals("BLUE_ICE")) {
            return BLUE_ICE;
        }
        if (name.contains("ICE")) {
            return ICE;
        }
        if (name.equals("LADDER") || name.equals("VINE") || name.equals("SCAFFOLDING")
                || name.contains("TWISTING_VINES") || name.contains("WEEPING_VINES")) {
            return CLIMBABLE;
        }
        if (name.contains("WATER") || name.equals("BUBBLE_COLUMN") || name.equals("KELP") || name.equals("SEAGRASS")) {
            return WATER;
        }
        if (name.contains("LAVA")) {
            return LAVA;
        }
        if (name.equals("COBWEB") || name.equals("WEB")) {
            return COBWEB;
        }
        if (name.equals("SOUL_SAND")) {
            return SOUL_SAND;
        }
        if (name.contains("PISTON")) {
            return PISTON;
        }
        if (name.endsWith("_BED")) {
            return BED;
        }
        if (name.contains("GRASS") || name.contains("FLOWER") || name.equals("TORCH") || name.equals("REDSTONE_TORCH")
                || name.equals("LEVER") || name.contains("BUTTON") || name.contains("PRESSURE_PLATE")
                || name.contains("SIGN") || name.equals("SNOW") || name.equals("SUGAR_CANE") || name.equals("WHEAT")) {
            return AIR;
        }
        return SOLID;
    }
}
