package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles Folia-safe movement setbacks, graduated kick-before-ban punishments,
 * command-injection sanitization, and YAML persistence in punishments.yml.
 */
public final class PunishmentManager {
    private static final long SETBACK_COOLDOWN_NANOS = 1_000_000_000L; // 1.0s
    private static final long PUNISH_COOLDOWN_NANOS = 5_000_000_000L;  // 5.0s

    public record SafePosition(double x, double y, double z, float yaw, float pitch) {
    }

    public record KickRecord(int kicks, String lastCheck, String lastTimestamp) {
    }

    public record PunishmentDecision(boolean allowed, String reason, String checkName, double confidence, int signalFamilies, String timestamp) {
    }

    private final Plugin plugin;
    private volatile PaperConfig config;
    private final File storageFile;
    private final Object fileLock = new Object();

    private static final long SIGNAL_FRESHNESS_NANOS = 60_000_000_000L; // 60s
    private static final long SAME_EVENT_DEDUP_NANOS = 150_000_000L;   // 150ms

    private final ConcurrentHashMap<UUID, KickRecord> kickRecords = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, SafePosition> safePositions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> lastSetbackNanos = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> lastPunishNanos = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, PunishmentDecision> lastDecisions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Map<com.narostudios.perfectanticheat.core.violation.EvidenceCorrelator.SignalFamily, Long>> recentIndependentSignals =
            new ConcurrentHashMap<>();

    public PunishmentManager(Plugin plugin, PaperConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.storageFile = new File(plugin.getDataFolder(), "punishments.yml");
        loadFromDisk();
    }

    public void updateConfig(PaperConfig config) {
        this.config = config;
    }

    public void recordSafePosition(UUID playerId, double x, double y, double z, float yaw, float pitch) {
        if (playerId == null) {
            return;
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            return;
        }
        safePositions.put(playerId, new SafePosition(x, y, z, yaw, pitch));
    }

    public void clearSafePosition(UUID playerId) {
        if (playerId != null) {
            safePositions.remove(playerId);
        }
    }

    public void removeVolatilePlayer(UUID playerId) {
        if (playerId != null) {
            safePositions.remove(playerId);
            lastSetbackNanos.remove(playerId);
            lastPunishNanos.remove(playerId);
            lastDecisions.remove(playerId);
            recentIndependentSignals.remove(playerId);
        }
    }

    public PunishmentDecision lastDecision(UUID playerId) {
        return playerId == null ? null : lastDecisions.get(playerId);
    }

    public int getKicks(UUID playerId) {
        KickRecord rec = kickRecords.get(playerId);
        return rec != null ? rec.kicks() : 0;
    }

    public KickRecord getKickRecord(UUID playerId) {
        return kickRecords.get(playerId);
    }

    public void resetKicks(UUID playerId) {
        if (playerId == null) {
            return;
        }
        kickRecords.remove(playerId);
        saveAsync();
    }

    public void handleViolations(UUID playerId, String playerName, List<ViolationEvent> events,
                                 EnvironmentContext env, double rttMs) {
        if (events == null || events.isEmpty()) {
            return;
        }
        PaperConfig active = this.config;
        long nowNanos = System.nanoTime();

        boolean setbackTriggered = false;
        ViolationEvent punishCandidate = null;

        for (ViolationEvent event : events) {
            recordIndependentSignal(playerId, event, active, nowNanos);
            if (!setbackTriggered && event.shouldSetback()) {
                setbackTriggered = tryTriggerSetback(playerId, nowNanos);
            }
            if (punishCandidate == null && isPunishEligible(playerId, event, active, env, rttMs, nowNanos)) {
                punishCandidate = event;
            }
        }

        if (punishCandidate != null) {
            boolean[] shouldExecute = {false};
            lastPunishNanos.compute(playerId, (id, prevPunish) -> {
                if (prevPunish == null || (nowNanos - prevPunish) >= PUNISH_COOLDOWN_NANOS) {
                    shouldExecute[0] = true;
                    return nowNanos;
                }
                return prevPunish;
            });
            if (shouldExecute[0]) {
                executePunishment(playerId, playerName, punishCandidate, active);
            }
        }
    }

    private void recordIndependentSignal(UUID playerId, ViolationEvent event, PaperConfig active, long nowNanos) {
        if (playerId == null || event == null) {
            return;
        }
        if (event.experimental() && !active.allowExperimentalPunish()) {
            return;
        }
        if (event.confidence() < active.minCorrelatedConfidence()) {
            return;
        }
        String mode = active.punishMode(event.checkName());
        if ("none".equals(mode)) {
            return;
        }
        var family = com.narostudios.perfectanticheat.core.violation.EvidenceCorrelator.familyFor(
                event.checkName(), event.category()
        );
        Map<com.narostudios.perfectanticheat.core.violation.EvidenceCorrelator.SignalFamily, Long> map =
                recentIndependentSignals.computeIfAbsent(playerId, id -> new ConcurrentHashMap<>());
        map.entrySet().removeIf(e -> (nowNanos - e.getValue()) < 0L || (nowNanos - e.getValue()) > SIGNAL_FRESHNESS_NANOS);
        map.compute(family, (f, prevNanos) -> {
            if (prevNanos == null || (nowNanos - prevNanos) >= SAME_EVENT_DEDUP_NANOS) {
                return nowNanos;
            }
            return prevNanos;
        });
    }

    private int independentSignalCount(UUID playerId, long nowNanos) {
        if (playerId == null) {
            return 0;
        }
        Map<com.narostudios.perfectanticheat.core.violation.EvidenceCorrelator.SignalFamily, Long> map =
                recentIndependentSignals.get(playerId);
        if (map == null || map.isEmpty()) {
            return 0;
        }
        map.entrySet().removeIf(e -> (nowNanos - e.getValue()) < 0L || (nowNanos - e.getValue()) > SIGNAL_FRESHNESS_NANOS);
        return map.size();
    }

    private boolean isPunishEligible(UUID playerId, ViolationEvent event, PaperConfig active, EnvironmentContext env,
                                     double rttMs, long nowNanos) {
        int families = independentSignalCount(playerId, nowNanos);
        String reason = null;
        if (!active.punishmentsEnabled()) {
            reason = "REJECTED_PUNISHMENTS_DISABLED";
        } else if ("Network.ProtocolSequence".equals(event.checkName())) {
            reason = "REJECTED_PROTOCOL_SEQUENCE_HARD_CAP";
        } else if (env != null && env.joinOrTeleportGrace()) {
            reason = "REJECTED_JOIN_OR_TELEPORT_GRACE";
        } else if (!event.shouldPunish()) {
            reason = "REJECTED_BELOW_CHECK_MAX_VL";
        } else if (event.experimental() && !active.allowExperimentalPunish()) {
            reason = "REJECTED_EXPERIMENTAL_CHECK";
        } else if (event.confidence() < active.minCorrelatedConfidence()) {
            reason = "REJECTED_LOW_CONFIDENCE";
        } else if (active.tpsProtectionEnabled() && env != null && env.serverTps() < active.minTpsForPunish()) {
            reason = "REJECTED_LOW_TPS";
        } else if (rttMs > active.maxPunishPingMs()) {
            reason = "REJECTED_HIGH_PING";
        } else if (families < active.minCorrelatedSignals()) {
            reason = "REJECTED_INSUFFICIENT_INDEPENDENT_FAMILIES";
        }

        if (reason != null) {
            lastDecisions.put(playerId, new PunishmentDecision(
                    false, reason, event.checkName(), event.confidence(), families, Instant.now().toString()));
            return false;
        }

        String mode = active.punishMode(event.checkName());
        boolean allowed = "kick".equals(mode) ? active.autoKickEnabled() : "ban".equals(mode);
        String allowReason = allowed
                ? ("ban".equals(mode) ? "ALLOWED_BAN" : "ALLOWED_KICK")
                : "REJECTED_MODE_" + mode.toUpperCase(Locale.ROOT);
        lastDecisions.put(playerId, new PunishmentDecision(
                allowed, allowReason, event.checkName(), event.confidence(), families, Instant.now().toString()));
        return allowed;
    }

    private boolean tryTriggerSetback(UUID playerId, long nowNanos) {
        Long prev = lastSetbackNanos.get(playerId);
        if (prev != null && (nowNanos - prev) < SETBACK_COOLDOWN_NANOS) {
            return false;
        }
        SafePosition safe = safePositions.get(playerId);
        if (safe == null) {
            return false;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return false;
        }
        lastSetbackNanos.put(playerId, nowNanos);
        player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) {
                return;
            }
            Location target = new Location(player.getWorld(), safe.x(), safe.y(), safe.z(), safe.yaw(), safe.pitch());
            player.teleportAsync(target);
        }, null);
        return true;
    }

    private void executePunishment(UUID playerId, String playerName, ViolationEvent event, PaperConfig active) {
        String mode = active.punishMode(event.checkName());
        int kicksBeforeBan = active.kicksBeforeBan();
        boolean banOnKicks = active.banOnKicksEnabled();

        boolean shouldBan = "ban".equals(mode) || (banOnKicks && kicksBeforeBan == 0);
        int currentKicks;

        if (!shouldBan) {
            KickRecord updated = kickRecords.compute(playerId, (id, prev) -> {
                int nextCount = (prev != null ? prev.kicks() : 0) + 1;
                return new KickRecord(nextCount, event.checkName(), Instant.now().toString());
            });
            currentKicks = updated.kicks();
            if (banOnKicks && currentKicks >= kicksBeforeBan) {
                shouldBan = true;
            }
        } else {
            currentKicks = getKicks(playerId);
        }

        if (shouldBan) {
            if (active.resetKicksOnBan()) {
                kickRecords.remove(playerId);
            }
            saveAsync();

            String safePlayer = sanitizeIdentifier(playerName);
            String safeCheck = sanitizeReasonText(event.checkName());
            String vlStr = String.format(Locale.ROOT, "%.1f", event.totalViolationLevel());
            String reason = sanitizeReasonText(active.banReason()
                    .replace("{player}", safePlayer)
                    .replace("{check}", safeCheck)
                    .replace("{vl}", vlStr)
                    .replace("{kicks}", String.valueOf(currentKicks)));

            String cmd = active.banCommand()
                    .replace("{player}", safePlayer)
                    .replace("{uuid}", playerId.toString())
                    .replace("{check}", safeCheck)
                    .replace("{vl}", vlStr)
                    .replace("{kicks}", String.valueOf(currentKicks))
                    .replace("{reason}", reason);

            if (!safePlayer.isEmpty() && !cmd.isBlank()) {
                Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                });
            }

            if (active.broadcastBanEnabled()) {
                broadcastPunishment(
                        active.broadcastBanMessage(),
                        active.broadcastBanStaffOnly(),
                        buildPlaceholders(active, playerName, event, currentKicks, kicksBeforeBan, reason)
                );
            }
            return;
        }

        saveAsync();

        Map<String, String> placeholders = buildPlaceholders(
                active,
                playerName,
                event,
                currentKicks,
                kicksBeforeBan,
                event.evidence()
        );
        Component kickComponent = PaperConfig.deserializeLegacy(active.kickMessage(), placeholders);

        Player player = Bukkit.getPlayer(playerId);
        if (player != null && player.isOnline()) {
            player.getScheduler().run(plugin, task -> {
                if (player.isOnline()) {
                    player.kick(kickComponent);
                }
            }, null);
        }

        if (active.broadcastKickEnabled()) {
            broadcastPunishment(
                    active.broadcastKickMessage(),
                    active.broadcastKickStaffOnly(),
                    placeholders
            );
        }
    }

    private void broadcastPunishment(String template, boolean staffOnly, Map<String, String> placeholders) {
        Component msg = PaperConfig.deserializeLegacy(template, placeholders);
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            Bukkit.getConsoleSender().sendMessage(msg);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (!staffOnly || online.hasPermission("perfectanticheat.alerts")) {
                    online.sendMessage(msg);
                }
            }
        });
    }

    private static Map<String, String> buildPlaceholders(
            PaperConfig active,
            String playerName,
            ViolationEvent event,
            int kicks,
            int kicksBeforeBan,
            String reason
    ) {
        Map<String, String> map = new HashMap<>();
        map.put("{prefix}", active.prefix());
        map.put("{player}", playerName == null ? "Unknown" : playerName);
        map.put("{check}", event.checkName());
        map.put("{vl}", String.format(Locale.ROOT, "%.1f", event.totalViolationLevel()));
        map.put("{kicks}", String.valueOf(kicks));
        map.put("{kicks_before_ban}", String.valueOf(kicksBeforeBan));
        map.put("{reason}", reason == null ? "" : reason);
        return map;
    }

    private static String sanitizeIdentifier(String input) {
        if (input == null) {
            return "";
        }
        return input.replaceAll("[^a-zA-Z0-9_.]", "");
    }

    private static String sanitizeReasonText(String input) {
        if (input == null) {
            return "";
        }
        return input.replaceAll("[\\r\\n;|&$`\"'\\\\\\p{Cntrl}]", "").trim();
    }

    private void loadFromDisk() {
        synchronized (fileLock) {
            if (!storageFile.isFile()) {
                return;
            }
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(storageFile);
            ConfigurationSection players = yaml.getConfigurationSection("players");
            if (players == null) {
                return;
            }
            for (String key : players.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    int kicks = players.getInt(key + ".kicks", 0);
                    String lastCheck = players.getString(key + ".last-check", "");
                    String lastTs = players.getString(key + ".last-timestamp", "");
                    if (kicks > 0) {
                        kickRecords.put(uuid, new KickRecord(kicks, lastCheck, lastTs));
                    }
                } catch (IllegalArgumentException ignored) {
                    // Skip malformed UUID keys
                }
            }
        }
    }

    private void saveAsync() {
        Map<UUID, KickRecord> snapshot = new HashMap<>(kickRecords);
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> writeSnapshot(snapshot));
    }

    public void saveSync() {
        writeSnapshot(new HashMap<>(kickRecords));
    }

    private void writeSnapshot(Map<UUID, KickRecord> snapshot) {
        synchronized (fileLock) {
            File parent = storageFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            YamlConfiguration yaml = new YamlConfiguration();
            for (Map.Entry<UUID, KickRecord> entry : snapshot.entrySet()) {
                String base = "players." + entry.getKey() + ".";
                KickRecord rec = entry.getValue();
                yaml.set(base + "kicks", rec.kicks());
                yaml.set(base + "last-check", rec.lastCheck());
                yaml.set(base + "last-timestamp", rec.lastTimestamp());
            }
            try {
                yaml.save(storageFile);
            } catch (IOException ex) {
                plugin.getLogger().warning("Failed to save punishments.yml: " + ex.getMessage());
            }
        }
    }
}
