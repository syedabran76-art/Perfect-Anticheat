package com.narostudios.perfectanticheat.api;

/**
 * Server-sampled AABB collision and surface context for movement physics prediction.
 */
public record CollisionContext(
        boolean groundSupported,
        boolean headBlocked,
        boolean horizontallyCollided,
        boolean onHoney,
        boolean inCobweb,
        boolean onSoulSand
) {
    public static final CollisionContext NONE =
            new CollisionContext(true, false, false, false, false, false);
}
