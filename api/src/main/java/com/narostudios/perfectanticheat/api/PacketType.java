package com.narostudios.perfectanticheat.api;

/**
 * Transport-agnostic packet types processed by Perfect Anticheat's packet engine.
 */
public enum PacketType {
    POSITION,
    POSITION_LOOK,
    LOOK,
    FLYING,
    ATTACK_ENTITY,
    BLOCK_PLACE,
    BLOCK_DIG,
    INVENTORY_ACTION,
    KEEP_ALIVE_ACK,
    PING_ACK,
    SERVER_VELOCITY,
    HELD_ITEM_SLOT,
    INVENTORY_CLICK,
    OFFHAND_SWAP,
    ELYTRA_GLIDE,
    USE_ITEM,
    VEHICLE_MOVE
}
