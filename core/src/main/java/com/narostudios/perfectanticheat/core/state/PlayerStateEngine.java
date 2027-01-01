package com.narostudios.perfectanticheat.core.state;

import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.core.entities.CompensatedEntities;
import com.narostudios.perfectanticheat.core.network.LatencyCompensator;
import com.narostudios.perfectanticheat.core.replay.PacketReplayRecorder;
import com.narostudios.perfectanticheat.core.world.CompensatedWorld;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe per-player state store designed for Folia regionized threading and Netty I/O isolation.
 */
public final class PlayerStateEngine {
    public static final class PlayerState {
        private static final int MAX_PENDING_PINGS = 64;

        private final LatencyCompensator latency = new LatencyCompensator();
        private final PacketReplayRecorder replay;
        private final CompensatedWorld world = new CompensatedWorld();
        private final CompensatedEntities entities = new CompensatedEntities();
        private final AtomicLong sequenceCounter = new AtomicLong(0L);
        private final Map<Long, Long> pendingPings = new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Long> eldest) {
                return size() > MAX_PENDING_PINGS;
            }
        };

        private PacketFrame lastMovementFrame;
        private PacketFrame lastAnyFrame;
        private int airTicks;
        private long lastAttackNanos;
        private int recentClicks;
        private volatile boolean usingItem;

        public PlayerState(int replayCapacity) {
            this.replay = new PacketReplayRecorder(replayCapacity);
        }

        public LatencyCompensator latency() {
            return latency;
        }

        public PacketReplayRecorder replay() {
            return replay;
        }

        public CompensatedWorld world() {
            return world;
        }

        public CompensatedEntities entities() {
            return entities;
        }

        public boolean isUsingItem() {
            return usingItem;
        }

        public void setUsingItem(boolean usingItem) {
            this.usingItem = usingItem;
        }

        public long nextSequenceId() {
            return sequenceCounter.incrementAndGet();
        }

        public synchronized PacketFrame lastMovementFrame() {
            return lastMovementFrame;
        }

        public synchronized PacketFrame lastAnyFrame() {
            return lastAnyFrame;
        }

        public synchronized void updateMovementFrame(PacketFrame frame) {
            this.lastMovementFrame = frame;
            this.lastAnyFrame = frame;
            if (frame.onGround() || frame.inLiquid() || frame.gliding()) {
                airTicks = 0;
            } else {
                airTicks++;
            }
            replay.record(frame);
        }

        public synchronized void recordNonMovementFrame(PacketFrame frame) {
            this.lastAnyFrame = frame;
            replay.record(frame);
        }

        public synchronized void registerPendingPing(long nonce, long sentNanos) {
            pendingPings.put(nonce, sentNanos);
        }

        public synchronized OptionalDouble completePendingPing(long nonce, long ackNanos) {
            Long sentNanos = pendingPings.remove(nonce);
            if (sentNanos == null || ackNanos < sentNanos) {
                return OptionalDouble.empty();
            }
            double rttMs = (ackNanos - sentNanos) / 1_000_000.0;
            latency.recordSample(rttMs);
            return OptionalDouble.of(rttMs);
        }

        public synchronized int airTicks() {
            return airTicks;
        }

        public synchronized long lastAttackNanos() {
            return lastAttackNanos;
        }

        public synchronized void recordAttack(long nanos) {
            if (nanos - lastAttackNanos < 1_000_000_000L) {
                recentClicks++;
            } else {
                recentClicks = 1;
            }
            lastAttackNanos = nanos;
        }

        public synchronized int recentClicks() {
            return recentClicks;
        }
    }

    private final Map<UUID, PlayerState> states = new ConcurrentHashMap<>();
    private final int replayCapacity;

    public PlayerStateEngine(int replayCapacity) {
        this.replayCapacity = replayCapacity;
    }

    public PlayerState getOrCreate(UUID playerId) {
        return states.computeIfAbsent(playerId, id -> new PlayerState(replayCapacity));
    }

    public void remove(UUID playerId) {
        states.remove(playerId);
    }

    public int activePlayerCount() {
        return states.size();
    }
}
