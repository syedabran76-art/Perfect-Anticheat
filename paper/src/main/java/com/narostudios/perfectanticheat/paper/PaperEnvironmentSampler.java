package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.EnvironmentContext;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Samples Bukkit/Folia world and entity state on each player's owning region thread and caches
 * volatile snapshots so Netty packet threads never invoke blocking Bukkit world APIs.
 */
public final class PaperEnvironmentSampler implements Listener {
    private static final long KNOCKBACK_GRACE_NANOS = 1_500_000_000L;
    private static final long ENTITY_BOUNDS_TTL_NANOS = 5_000_000_000L;
    private static final double NEARBY_ENTITY_RADIUS = 8.0;

    public record EntityBounds(
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ,
            long updatedNanos
    ) {
        public static EntityBounds from(BoundingBox box, long nowNanos) {
            return new EntityBounds(
                    box.getMinX(), box.getMinY(), box.getMinZ(),
                    box.getMaxX(), box.getMaxY(), box.getMaxZ(),
                    nowNanos
            );
        }

        public double distanceToPoint(double x, double y, double z) {
            double dx = clampDelta(x, minX, maxX);
            double dy = clampDelta(y, minY, maxY);
            double dz = clampDelta(z, minZ, maxZ);
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        private static double clampDelta(double value, double min, double max) {
            if (value < min) {
                return min - value;
            }
            if (value > max) {
                return value - max;
            }
            return 0.0;
        }
    }

    private static final class PlayerStateCache {
        private volatile EnvironmentContext context = EnvironmentContext.NORMAL;
        private volatile boolean inLiquid;
        private volatile boolean gliding;
        private volatile double eyeHeight = 1.62;
        private volatile int clientProtocolVersion = EnvironmentContext.LATEST_PROTOCOL_VERSION;
        private volatile long lastKnockbackNanos;
    }

    private final Plugin plugin;
    private final ConcurrentHashMap<UUID, PlayerStateCache> playerCaches = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, EntityBounds> entityBoundsCache = new ConcurrentHashMap<>();

    public PaperEnvironmentSampler(Plugin plugin) {
        this.plugin = plugin;
    }

    public void startAllOnline() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            startSampling(player);
        }
    }

    public void startSampling(Player player) {
        UUID playerId = player.getUniqueId();
        playerCaches.computeIfAbsent(playerId, id -> new PlayerStateCache());
        player.getScheduler().runAtFixedRate(
                plugin,
                task -> samplePlayer(player),
                () -> removePlayer(playerId),
                1L,
                1L
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        startSampling(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof Player player) {
            recordKnockback(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerVelocity(PlayerVelocityEvent event) {
        recordKnockback(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(EntityDeathEvent event) {
        entityBoundsCache.remove(event.getEntity().getEntityId());
    }

    public void recordKnockback(UUID playerId) {
        PlayerStateCache cache = playerCaches.computeIfAbsent(playerId, id -> new PlayerStateCache());
        cache.lastKnockbackNanos = System.nanoTime();
    }

    public void recordClientProtocolVersion(UUID playerId, int protocolVersion) {
        if (protocolVersion <= 0) {
            return;
        }
        PlayerStateCache cache = playerCaches.computeIfAbsent(playerId, id -> new PlayerStateCache());
        if (cache.clientProtocolVersion != protocolVersion) {
            cache.clientProtocolVersion = protocolVersion;
        }
    }

    /**
     * Runs strictly on the player's owning region/entity thread via EntityScheduler.
     */
    private void samplePlayer(Player player) {
        if (!player.isOnline()) {
            return;
        }
        UUID playerId = player.getUniqueId();
        PlayerStateCache cache = playerCaches.computeIfAbsent(playerId, id -> new PlayerStateCache());
        long nowNanos = System.nanoTime();

        Location loc = player.getLocation();
        int blockX = loc.getBlockX();
        int feetY = loc.getBlockY();
        int belowY = (int) Math.floor(loc.getY() - 0.2);
        int blockZ = loc.getBlockZ();

        Block feetBlock = player.getWorld().getBlockAt(blockX, feetY, blockZ);
        Block belowBlock = player.getWorld().getBlockAt(blockX, belowY, blockZ);
        Material belowType = belowBlock.getType();

        boolean onIce = Tag.ICE.isTagged(belowType);
        boolean onSlime = belowType == Material.SLIME_BLOCK;
        boolean onClimbable = Tag.CLIMBABLE.isTagged(feetBlock.getType()) || player.isClimbing();
        boolean inLiquid = player.isInWater() || player.isInLava() || feetBlock.isLiquid();
        boolean gliding = player.isGliding();
        boolean hasSpeed = player.hasPotionEffect(PotionEffectType.SPEED);
        boolean hasJumpBoost = player.hasPotionEffect(PotionEffectType.JUMP_BOOST);
        boolean knockbackGrace = isKnockbackActive(cache.lastKnockbackNanos, nowNanos);

        double rawTps = 20.0;
        try {
            double[] tps = plugin.getServer().getTPS();
            if (tps != null && tps.length > 0 && Double.isFinite(tps[0]) && tps[0] > 0.0) {
                rawTps = tps[0];
            }
        } catch (Throwable ignored) {
            rawTps = 20.0;
        }
        double serverTps = Math.min(20.0, Math.max(0.1, rawTps));

        double sampledEyeHeight = player.getEyeHeight();
        cache.eyeHeight = (Double.isFinite(sampledEyeHeight) && sampledEyeHeight > 0.0) ? sampledEyeHeight : 1.62;
        cache.inLiquid = inLiquid;
        cache.gliding = gliding;
        cache.context = new EnvironmentContext(
                onIce,
                onSlime,
                onClimbable,
                hasSpeed,
                hasJumpBoost,
                knockbackGrace,
                serverTps,
                cache.clientProtocolVersion
        );

        entityBoundsCache.put(player.getEntityId(), EntityBounds.from(player.getBoundingBox(), nowNanos));
        for (Entity nearby : player.getNearbyEntities(NEARBY_ENTITY_RADIUS, NEARBY_ENTITY_RADIUS, NEARBY_ENTITY_RADIUS)) {
            entityBoundsCache.put(nearby.getEntityId(), EntityBounds.from(nearby.getBoundingBox(), nowNanos));
        }
    }

    public EnvironmentContext environmentFor(UUID playerId) {
        PlayerStateCache cache = playerCaches.get(playerId);
        if (cache == null) {
            return EnvironmentContext.NORMAL;
        }
        EnvironmentContext ctx = cache.context;
        boolean activeKb = isKnockbackActive(cache.lastKnockbackNanos, System.nanoTime());
        int protocolVersion = cache.clientProtocolVersion;
        if (ctx.knockbackGrace() == activeKb && ctx.clientProtocolVersion() == protocolVersion) {
            return ctx;
        }
        return new EnvironmentContext(
                ctx.onIce(),
                ctx.onSlime(),
                ctx.onClimbable(),
                ctx.hasSpeedEffect(),
                ctx.hasJumpBoost(),
                activeKb,
                ctx.serverTps(),
                protocolVersion
        );
    }

    public boolean isInLiquid(UUID playerId) {
        PlayerStateCache cache = playerCaches.get(playerId);
        return cache != null && cache.inLiquid;
    }

    public boolean isGliding(UUID playerId) {
        PlayerStateCache cache = playerCaches.get(playerId);
        return cache != null && cache.gliding;
    }

    public double eyeHeight(UUID playerId) {
        PlayerStateCache cache = playerCaches.get(playerId);
        return cache != null ? cache.eyeHeight : 1.62;
    }

    public int clientProtocolVersion(UUID playerId) {
        PlayerStateCache cache = playerCaches.get(playerId);
        return cache != null ? cache.clientProtocolVersion : EnvironmentContext.LATEST_PROTOCOL_VERSION;
    }

    public EntityBounds cachedEntityBounds(int entityId) {
        EntityBounds bounds = entityBoundsCache.get(entityId);
        if (bounds == null) {
            return null;
        }
        if ((System.nanoTime() - bounds.updatedNanos()) > ENTITY_BOUNDS_TTL_NANOS) {
            entityBoundsCache.remove(entityId, bounds);
            return null;
        }
        return bounds;
    }

    public double computeEyeToEntityDistance(double eyeX, double eyeY, double eyeZ, int targetEntityId) {
        EntityBounds target = cachedEntityBounds(targetEntityId);
        return target != null ? target.distanceToPoint(eyeX, eyeY, eyeZ) : 0.0;
    }

    public void removePlayer(UUID playerId) {
        playerCaches.remove(playerId);
    }

    public void removeEntityBounds(int entityId) {
        entityBoundsCache.remove(entityId);
    }

    public void clearAll() {
        playerCaches.clear();
        entityBoundsCache.clear();
    }

    private static boolean isKnockbackActive(long lastKnockbackNanos, long nowNanos) {
        return lastKnockbackNanos != 0L && (nowNanos - lastKnockbackNanos) <= KNOCKBACK_GRACE_NANOS;
    }
}
