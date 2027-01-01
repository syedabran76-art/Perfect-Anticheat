package com.narostudios.perfectanticheat.core.entities;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player replicated entity registry.
 * Bounded to MAX_ENTITIES so malicious/dense entity packets cannot exhaust memory.
 */
public final class CompensatedEntities {
    public static final int MAX_ENTITIES = 1024;

    private final Map<Integer, TrackedEntity> entities = new ConcurrentHashMap<>();

    public void clear() {
        entities.clear();
    }

    public int size() {
        return entities.size();
    }

    public void spawnEntity(int entityId, String typeName, double x, double y, double z, int protocolVersion, long nowNanos) {
        if (entities.size() >= MAX_ENTITIES && !entities.containsKey(entityId)) {
            return;
        }
        double halfWidth = defaultHalfWidth(typeName, protocolVersion);
        double height = defaultHeight(typeName, protocolVersion);
        entities.put(entityId, new TrackedEntity(entityId, typeName, x, y, z, halfWidth, height, nowNanos));
    }

    public void moveEntityRelative(int entityId, double dx, double dy, double dz, long nowNanos) {
        TrackedEntity entity = entities.get(entityId);
        if (entity != null) {
            entity.moveRelative(dx, dy, dz, nowNanos);
        }
    }

    public void teleportEntity(int entityId, double x, double y, double z, long nowNanos) {
        TrackedEntity entity = entities.get(entityId);
        if (entity != null) {
            entity.teleport(x, y, z, nowNanos);
        }
    }

    public void setEntityVelocity(int entityId, double vx, double vy, double vz) {
        TrackedEntity entity = entities.get(entityId);
        if (entity != null) {
            entity.setVelocity(vx, vy, vz);
        }
    }

    public void setPassengers(int vehicleId, int[] passengerIds) {
        if (passengerIds == null) {
            return;
        }
        for (int pid : passengerIds) {
            TrackedEntity entity = entities.get(pid);
            if (entity != null) {
                entity.setVehicleId(vehicleId);
            }
        }
    }

    public void destroyEntities(int[] entityIds) {
        if (entityIds == null) {
            return;
        }
        for (int id : entityIds) {
            entities.remove(id);
        }
    }

    public TrackedEntity get(int entityId) {
        return entities.get(entityId);
    }

    public double rewindDistance(int entityId, double eyeX, double eyeY, double eyeZ,
                                 long attackNanos, double rttMs, double jitterMs) {
        TrackedEntity entity = entities.get(entityId);
        if (entity == null) {
            return -1.0;
        }
        return entity.minimumDistanceInWindow(eyeX, eyeY, eyeZ, attackNanos, rttMs, jitterMs);
    }

    private static double defaultHalfWidth(String typeName, int protocolVersion) {
        if (typeName == null) return 0.30;
        String upper = typeName.toUpperCase(java.util.Locale.ROOT);
        if (upper.contains("BOAT")) return 0.6875;
        if (upper.contains("HORSE") || upper.contains("CAMEL") || upper.contains("RAVAGER")) return 0.70;
        if (upper.contains("IRON_GOLEM")) return 0.70;
        if (upper.contains("ENDER_DRAGON")) return 8.0;
        if (upper.contains("SLIME") || upper.contains("MAGMA_CUBE")) return 1.02;
        if (upper.contains("PLAYER")) {
            // 1.8 clients have 0.1 extra hitbox margin in legacy combat
            return (protocolVersion > 0 && protocolVersion <= 47) ? 0.40 : 0.30;
        }
        return 0.35;
    }

    private static double defaultHeight(String typeName, int protocolVersion) {
        if (typeName == null) return 1.80;
        String upper = typeName.toUpperCase(java.util.Locale.ROOT);
        if (upper.contains("BOAT")) return 0.5625;
        if (upper.contains("HORSE") || upper.contains("CAMEL")) return 1.60;
        if (upper.contains("IRON_GOLEM")) return 2.70;
        if (upper.contains("ENDERMAN")) return 2.90;
        return 1.80;
    }
}
