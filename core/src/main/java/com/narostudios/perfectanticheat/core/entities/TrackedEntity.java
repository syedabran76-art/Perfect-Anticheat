package com.narostudios.perfectanticheat.core.entities;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Per-player tracked entity with a bounded ring buffer of historical positions/hitboxes
 * for RTT + jitter-compensated combat rewind.
 */
public final class TrackedEntity {
    public static final int MAX_SNAPSHOTS = 20;

    public record Snapshot(
            long timestampNanos,
            double x,
            double y,
            double z,
            double halfWidth,
            double height
    ) {
        public double distanceToEye(double eyeX, double eyeY, double eyeZ) {
            double dx = Math.max(0.0, Math.abs(eyeX - x) - halfWidth);
            double dz = Math.max(0.0, Math.abs(eyeZ - z) - halfWidth);
            double dy;
            if (eyeY < y) {
                dy = y - eyeY;
            } else if (eyeY > y + height) {
                dy = eyeY - (y + height);
            } else {
                dy = 0.0;
            }
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    private final int entityId;
    private final String typeName;
    private final Deque<Snapshot> history = new ArrayDeque<>(MAX_SNAPSHOTS);
    private double x;
    private double y;
    private double z;
    private double halfWidth;
    private double height;
    private int vehicleId = -1;
    private double velocityX;
    private double velocityY;
    private double velocityZ;

    public TrackedEntity(int entityId, String typeName, double x, double y, double z, double halfWidth, double height, long nowNanos) {
        this.entityId = entityId;
        this.typeName = typeName == null ? "UNKNOWN" : typeName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.halfWidth = halfWidth;
        this.height = height;
        recordSnapshot(nowNanos);
    }

    public int entityId() {
        return entityId;
    }

    public String typeName() {
        return typeName;
    }

    public synchronized void moveRelative(double dx, double dy, double dz, long nowNanos) {
        this.x += dx;
        this.y += dy;
        this.z += dz;
        recordSnapshot(nowNanos);
    }

    public synchronized void teleport(double x, double y, double z, long nowNanos) {
        this.x = x;
        this.y = y;
        this.z = z;
        recordSnapshot(nowNanos);
    }

    public synchronized void setVelocity(double vx, double vy, double vz) {
        this.velocityX = vx;
        this.velocityY = vy;
        this.velocityZ = vz;
    }

    public synchronized void setVehicleId(int vehicleId) {
        this.vehicleId = vehicleId;
    }

    public synchronized int vehicleId() {
        return vehicleId;
    }

    public synchronized double velocityX() {
        return velocityX;
    }

    public synchronized double velocityY() {
        return velocityY;
    }

    public synchronized double velocityZ() {
        return velocityZ;
    }

    public synchronized Snapshot latest() {
        return history.peekLast();
    }

    /**
     * Returns the closest historical bounding-box distance to the attacker's eye within
     * [attackNanos - rttNanos - jitterNanos - 50ms, attackNanos].
     */
    public synchronized double minimumDistanceInWindow(double eyeX, double eyeY, double eyeZ,
                                                      long attackNanos, double rttMs, double jitterMs) {
        long windowNanos = (long) ((Math.max(0.0, rttMs) + Math.max(0.0, jitterMs) + 50.0) * 1_000_000.0);
        long earliest = attackNanos - windowNanos;
        double minDist = Double.MAX_VALUE;
        for (Snapshot s : history) {
            if (s.timestampNanos() >= earliest && s.timestampNanos() <= attackNanos + 50_000_000L) {
                double d = s.distanceToEye(eyeX, eyeY, eyeZ);
                if (d < minDist) {
                    minDist = d;
                }
            }
        }
        if (minDist == Double.MAX_VALUE) {
            Snapshot last = history.peekLast();
            return last == null ? Double.MAX_VALUE : last.distanceToEye(eyeX, eyeY, eyeZ);
        }
        return minDist;
    }

    private void recordSnapshot(long nowNanos) {
        if (history.size() >= MAX_SNAPSHOTS) {
            history.pollFirst();
        }
        history.addLast(new Snapshot(nowNanos, x, y, z, halfWidth, height));
    }
}
