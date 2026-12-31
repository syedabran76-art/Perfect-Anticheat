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
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Samples Bukkit/Folia world and entity state on each player's owning region thread and caches
 * volatile snapshots so Netty packet threads never invoke blocking Bukkit world APIs.
 */
public final class PaperEnvironmentSampler implements Listener {
    public static final long JOIN_OR_TELEPORT_GRACE_NANOS = 2_500_000_000L;
    private static final long KNOCKBACK_GRACE_NANOS = 1_500_000_000L;
    private static final long ENTITY_BOUNDS_TTL_NANOS = 5_000_000_000L;
    private static final double NEARBY_ENTITY_RADIUS = 8.0;

    private static volatile boolean floodgateUnavailable;
    private static volatile Method floodgateGetInstanceMethod;
    private static volatile Method floodgateIsPlayerMethod;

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
        private volatile long joinOrTeleportGraceUntilNanos;
        private volatile boolean bedrockClient;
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
        getOrCreateCache(playerId);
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
        markJoinOrTeleportGrace(event.getPlayer().getUniqueId(), JOIN_OR_TELEPORT_GRACE_NANOS);
        startSampling(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        markJoinOrTeleportGrace(event.getPlayer().getUniqueId(), JOIN_OR_TELEPORT_GRACE_NANOS);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        markJoinOrTeleportGrace(event.getPlayer().getUniqueId(), JOIN_OR_TELEPORT_GRACE_NANOS);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        markJoinOrTeleportGrace(event.getPlayer().getUniqueId(), JOIN_OR_TELEPORT_GRACE_NANOS);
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

    public void markJoinOrTeleportGrace(UUID playerId, long durationNanos) {
        if (playerId == null || durationNanos <= 0L) {
            return;
        }
        long until = System.nanoTime() + durationNanos;
        if (until == 0L) {
            until = 1L;
        }
        PlayerStateCache cache = getOrCreateCache(playerId);
        long prev = cache.joinOrTeleportGraceUntilNanos;
        if (prev == 0L || (until - prev) > 0L) {
            cache.joinOrTeleportGraceUntilNanos = until;
        }
    }

    public boolean isInJoinOrTeleportGrace(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PlayerStateCache cache = playerCaches.get(playerId);
        return cache != null && isJoinOrTeleportGraceActive(cache.joinOrTeleportGraceUntilNanos, System.nanoTime());
    }

    public void recordKnockback(UUID playerId) {
        PlayerStateCache cache = getOrCreateCache(playerId);
        cache.lastKnockbackNanos = System.nanoTime();
    }

    public void recordClientProtocolVersion(UUID playerId, int protocolVersion) {
        if (protocolVersion <= 0) {
            return;
        }
        PlayerStateCache cache = getOrCreateCache(playerId);
        if (cache.clientProtocolVersion != protocolVersion) {
            cache.clientProtocolVersion = protocolVersion;
        }
    }

    private PlayerStateCache getOrCreateCache(UUID playerId) {
        return playerCaches.computeIfAbsent(playerId, id -> {
            PlayerStateCache cache = new PlayerStateCache();
            cache.bedrockClient = detectBedrockPlayer(id);
            return cache;
        });
    }

    /**
     * Runs strictly on the player's owning region/entity thread via EntityScheduler.
     */
    private void samplePlayer(Player player) {
        if (!player.isOnline()) {
            return;
        }
        UUID playerId = player.getUniqueId();
        PlayerStateCache cache = getOrCreateCache(playerId);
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
        boolean gliding = player.isGliding() || player.isRiptiding();
        boolean hasSpeed = player.hasPotionEffect(PotionEffectType.SPEED)
                || player.hasPotionEffect(PotionEffectType.DOLPHINS_GRACE);
        boolean hasJumpBoost = player.hasPotionEffect(PotionEffectType.JUMP_BOOST)
                || player.hasPotionEffect(PotionEffectType.LEVITATION)
                || player.hasPotionEffect(PotionEffectType.SLOW_FALLING);
        boolean knockbackGrace = isKnockbackActive(cache.lastKnockbackNanos, nowNanos);
        boolean joinOrTeleportGrace = isJoinOrTeleportGraceActive(cache.joinOrTeleportGraceUntilNanos, nowNanos)
                || player.isInsideVehicle();
        boolean bedrockClient = cache.bedrockClient;

        BoundingBox box = player.getBoundingBox();
        double minX = box.getMinX();
        double maxX = box.getMaxX();
        double minZ = box.getMinZ();
        double maxZ = box.getMaxZ();
        double minY = box.getMinY();
        double maxY = box.getMaxY();

        boolean onHoney = belowType == Material.HONEY_BLOCK;
        boolean onSoulSand = belowType == Material.SOUL_SAND || belowType == Material.SOUL_SOIL;
        Block headBlock = player.getWorld().getBlockAt(blockX, (int) Math.floor(maxY - 0.1), blockZ);
        boolean inCobweb = feetBlock.getType() == Material.COBWEB || headBlock.getType() == Material.COBWEB;

        boolean groundSupported = false;
        boolean headBlocked = false;
        boolean horizontallyCollided = false;

        double[] xs = {minX + 0.02, maxX - 0.02};
        double[] zs = {minZ + 0.02, maxZ - 0.02};
        int supportY = (int) Math.floor(minY - 0.15);
        int ceilingY = (int) Math.floor(maxY + 0.35);

        for (double cx : xs) {
            int bx = (int) Math.floor(cx);
            for (double cz : zs) {
                int bz = (int) Math.floor(cz);
                Block support = player.getWorld().getBlockAt(bx, supportY, bz);
                if (!support.isPassable() || support.isLiquid() || Tag.CLIMBABLE.isTagged(support.getType())) {
                    groundSupported = true;
                }
                Block ceiling = player.getWorld().getBlockAt(bx, ceilingY, bz);
                if (!ceiling.isPassable()) {
                    headBlocked = true;
                }
            }
        }

        double[] hxs = {minX - 0.08, maxX + 0.08};
        double[] hzs = {minZ - 0.08, maxZ + 0.08};
        for (double cx : hxs) {
            int bx = (int) Math.floor(cx);
            for (double cz : hzs) {
                int bz = (int) Math.floor(cz);
                if (!player.getWorld().getBlockAt(bx, feetY, bz).isPassable()
                        || !player.getWorld().getBlockAt(bx, feetY + 1, bz).isPassable()) {
                    horizontallyCollided = true;
                    break;
                }
            }
            if (horizontallyCollided) {
                break;
            }
        }

        com.narostudios.perfectanticheat.api.CollisionContext collision =
                new com.narostudios.perfectanticheat.api.CollisionContext(
                        groundSupported, headBlocked, horizontallyCollided, onHoney, inCobweb, onSoulSand
                );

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
                cache.clientProtocolVersion,
                joinOrTeleportGrace,
                bedrockClient,
                collision
        );

        entityBoundsCache.put(player.getEntityId(), EntityBounds.from(box, nowNanos));
        for (Entity nearby : player.getNearbyEntities(NEARBY_ENTITY_RADIUS, NEARBY_ENTITY_RADIUS, NEARBY_ENTITY_RADIUS)) {
            entityBoundsCache.put(nearby.getEntityId(), EntityBounds.from(nearby.getBoundingBox(), nowNanos));
        }
    }

    public EnvironmentContext environmentFor(UUID playerId) {
        PlayerStateCache cache = playerCaches.get(playerId);
        if (cache == null) {
            return EnvironmentContext.NORMAL;
        }
        long nowNanos = System.nanoTime();
        EnvironmentContext ctx = cache.context;
        boolean activeKb = isKnockbackActive(cache.lastKnockbackNanos, nowNanos);
        boolean activeGrace = isJoinOrTeleportGraceActive(cache.joinOrTeleportGraceUntilNanos, nowNanos);
        int protocolVersion = cache.clientProtocolVersion;
        boolean bedrockClient = cache.bedrockClient;
        if (ctx.knockbackGrace() == activeKb
                && ctx.clientProtocolVersion() == protocolVersion
                && ctx.joinOrTeleportGrace() == activeGrace
                && ctx.bedrockClient() == bedrockClient) {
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
                protocolVersion,
                activeGrace,
                bedrockClient,
                ctx.collision()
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

    private static boolean isJoinOrTeleportGraceActive(long untilNanos, long nowNanos) {
        return untilNanos != 0L && (untilNanos - nowNanos) > 0L;
    }

    private static boolean detectBedrockPlayer(UUID playerId) {
        if (playerId == null || floodgateUnavailable) {
            return false;
        }
        try {
            Method getInstance = floodgateGetInstanceMethod;
            Method isPlayer = floodgateIsPlayerMethod;
            if (getInstance == null || isPlayer == null) {
                synchronized (PaperEnvironmentSampler.class) {
                    if (floodgateUnavailable) {
                        return false;
                    }
                    if (floodgateGetInstanceMethod == null || floodgateIsPlayerMethod == null) {
                        Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                        floodgateGetInstanceMethod = apiClass.getMethod("getInstance");
                        floodgateIsPlayerMethod = apiClass.getMethod("isFloodgatePlayer", UUID.class);
                    }
                    getInstance = floodgateGetInstanceMethod;
                    isPlayer = floodgateIsPlayerMethod;
                }
            }
            Object instance = getInstance.invoke(null);
            if (instance == null) {
                return false;
            }
            return Boolean.TRUE.equals(isPlayer.invoke(instance, playerId));
        } catch (ClassNotFoundException ex) {
            floodgateUnavailable = true;
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
