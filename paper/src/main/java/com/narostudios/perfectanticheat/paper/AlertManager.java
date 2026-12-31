package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.ViolationEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages per-staff alert toggles and dispatches formatted Adventure violation alerts off the Netty thread.
 */
public final class AlertManager {
    private final Plugin plugin;
    private volatile PaperConfig config;
    private final ConcurrentHashMap<UUID, Boolean> alertOverrides = new ConcurrentHashMap<>();

    public AlertManager(Plugin plugin, PaperConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void updateConfig(PaperConfig config) {
        this.config = config;
    }

    public boolean isAlertsEnabled(UUID playerId) {
        return alertOverrides.getOrDefault(playerId, config.alertsEnabledByDefault());
    }

    public boolean toggleAlerts(UUID playerId) {
        boolean next = !isAlertsEnabled(playerId);
        alertOverrides.put(playerId, next);
        return next;
    }

    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            alertOverrides.remove(playerId);
        }
    }

    public void dispatchAlerts(List<ViolationEvent> alerts, double rttMs, double tps) {
        if (alerts == null || alerts.isEmpty()) {
            return;
        }
        PaperConfig active = this.config;
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            for (ViolationEvent alert : alerts) {
                if (alert.confidence() < active.alertsMinConfidence()) {
                    continue;
                }
                if (active.consoleAlerts()) {
                    plugin.getLogger().info(String.format(
                            Locale.ROOT,
                            "[PerfectAC] %s failed %s%s VL=%.2f/%.1f (conf=%.0f%%, ping=%.0fms, tps=%.1f) [%s]",
                            alert.playerName(),
                            alert.checkName(),
                            alert.experimental() ? " [EXP]" : "",
                            alert.totalViolationLevel(),
                            alert.maxVl(),
                            alert.confidence() * 100.0,
                            rttMs,
                            tps,
                            alert.evidence()
                    ));
                }

                Map<String, String> placeholders = new HashMap<>();
                placeholders.put("{prefix}", active.prefix());
                placeholders.put("{player}", alert.playerName());
                placeholders.put("{category}", alert.category().name());
                placeholders.put("{check}", alert.checkName());
                placeholders.put("{vl}", String.format(Locale.ROOT, "%.1f", alert.totalViolationLevel()));
                placeholders.put("{max_vl}", String.format(Locale.ROOT, "%.1f", alert.maxVl()));
                placeholders.put("{confidence}", String.format(Locale.ROOT, "%.0f", alert.confidence() * 100.0));
                placeholders.put("{ping}", String.format(Locale.ROOT, "%.0f", rttMs));
                placeholders.put("{tps}", String.format(Locale.ROOT, "%.1f", tps));
                placeholders.put("{exp}", alert.experimental() ? " [EXP]" : "");
                placeholders.put("{evidence}", alert.evidence() == null ? "" : alert.evidence());

                Component message = PaperConfig.deserializeLegacy(active.alertsFormat(), placeholders);
                if (active.alertsClickableProfile()) {
                    String safeName = sanitizePlayerArg(alert.playerName());
                    Component hover = PaperConfig.deserializeLegacy(
                            "&bPerfect Anticheat Telemetry\n"
                                    + "&7Player: &f{player}\n"
                                    + "&7Check: &b{check}{exp}\n"
                                    + "&7VL: &e{vl}&7/{max_vl} &8(&7Conf {confidence}%&8)\n"
                                    + "&7Ping: &f{ping}ms &8| &7TPS: &f{tps}\n"
                                    + "&7Details: &f{evidence}\n\n"
                                    + "&eClick to inspect profile",
                            placeholders
                    );
                    message = message
                            .hoverEvent(HoverEvent.showText(hover))
                            .clickEvent(ClickEvent.runCommand("/perfectac profile " + safeName));
                }

                for (Player staff : Bukkit.getOnlinePlayers()) {
                    if (staff.hasPermission("perfectanticheat.alerts") && isAlertsEnabled(staff.getUniqueId())) {
                        staff.sendMessage(message);
                    }
                }
            }
        });
    }

    private static String sanitizePlayerArg(String name) {
        if (name == null) {
            return "";
        }
        return name.replaceAll("[^a-zA-Z0-9_.]", "");
    }
}
