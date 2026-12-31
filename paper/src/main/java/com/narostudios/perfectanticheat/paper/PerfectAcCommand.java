package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.Check;
import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.CheckConfig;
import com.narostudios.perfectanticheat.api.PlayerProfileSnapshot;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.PacketEngine;
import com.narostudios.perfectanticheat.core.replay.DebugSnapshot;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Administrative command handler for /perfectac (and aliases /pac, /ac).
 */
public final class PerfectAcCommand implements BasicCommand {
    private static final List<String> SUBCOMMANDS = List.of(
            "reload", "alerts", "checks", "kicks", "resetkicks", "profile", "status", "export", "autokick", "autoban"
    );

    private final PerfectAnticheatPlugin plugin;
    private final PacketEngine engine;
    private final AlertManager alertManager;
    private final PunishmentManager punishmentManager;

    public PerfectAcCommand(
            PerfectAnticheatPlugin plugin,
            PacketEngine engine,
            AlertManager alertManager,
            PunishmentManager punishmentManager
    ) {
        this.plugin = plugin;
        this.engine = engine;
        this.alertManager = alertManager;
        this.punishmentManager = punishmentManager;
    }

    @Override
    public String permission() {
        return "perfectanticheat.admin";
    }

    @Override
    public void execute(CommandSourceStack stack, String[] args) {
        CommandSender sender = stack.getSender();
        if (!sender.hasPermission("perfectanticheat.admin")) {
            sendPrefixed(sender, "&cPermission denied.");
            return;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            if (!hasPerm(sender, "perfectanticheat.status")) {
                return;
            }
            handleStatus(sender);
            return;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                if (!hasPerm(sender, "perfectanticheat.reload")) return;
                handleReload(sender);
            }
            case "alerts" -> {
                if (!hasPerm(sender, "perfectanticheat.alerts")) return;
                handleAlerts(sender, args);
            }
            case "checks", "check" -> {
                if (!hasPerm(sender, "perfectanticheat.checks")) return;
                handleChecks(sender, args);
            }
            case "kicks" -> {
                if (!hasPerm(sender, "perfectanticheat.kicks")) return;
                handleKicks(sender, args);
            }
            case "resetkicks" -> {
                if (!hasPerm(sender, "perfectanticheat.resetkicks")) return;
                handleResetKicks(sender, args);
            }
            case "profile" -> {
                if (!hasPerm(sender, "perfectanticheat.profile")) return;
                handleProfile(sender, args);
            }
            case "export" -> {
                if (!hasPerm(sender, "perfectanticheat.export")) return;
                handleExport(sender, args);
            }
            case "autokick" -> {
                if (!hasPerm(sender, "perfectanticheat.autokick")) return;
                handleAutoKick(sender, args);
            }
            case "autoban" -> {
                if (!hasPerm(sender, "perfectanticheat.autoban")) return;
                handleAutoBan(sender, args);
            }
            default -> sendUsage(sender);
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack stack, String[] args) {
        CommandSender sender = stack.getSender();
        if (!sender.hasPermission("perfectanticheat.admin")) {
            return List.of();
        }
        if (args.length <= 1) {
            String prefix = args.length == 1 ? args[0].toLowerCase(Locale.ROOT) : "";
            return SUBCOMMANDS.stream().filter(s -> s.startsWith(prefix)).toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if ("checks".equals(sub) || "check".equals(sub)) {
                return engine.registeredChecks().stream()
                        .map(Check::name)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
            if ("kicks".equals(sub) || "resetkicks".equals(sub) || "profile".equals(sub) || "export".equals(sub)) {
                return Bukkit.getOnlinePlayers().stream()
                        .map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
            if ("alerts".equals(sub)) {
                return List.of("recent").stream().filter(s -> s.startsWith(prefix)).toList();
            }
            if ("autokick".equals(sub) || "autoban".equals(sub)) {
                return List.of("on", "off", "status").stream().filter(s -> s.startsWith(prefix)).toList();
            }
        }
        if (args.length == 3 && ("checks".equals(sub) || "check".equals(sub))) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            return List.of("on", "off").stream().filter(s -> s.startsWith(prefix)).toList();
        }
        return List.of();
    }

    private void handleStatus(CommandSender sender) {
        PaperConfig cfg = plugin.paperConfig();
        double tps = 20.0;
        try {
            double[] serverTps = Bukkit.getTPS();
            if (serverTps != null && serverTps.length > 0 && Double.isFinite(serverTps[0])) {
                tps = Math.min(20.0, Math.max(0.0, serverTps[0]));
            }
        } catch (Throwable ignored) {
        }
        sendPrefixed(sender, String.format(
                Locale.ROOT,
                "&fPlayers: &b%d &8| &fChecks: &b%d &8| &fAlerts: &b%d &8| &fTPS: &b%.1f &8| &fPunish: &b%s &8(&7AutoKick=%s, %d-KickBan=%s&8) &8| &7%s",
                engine.stateEngine().activePlayerCount(),
                engine.registeredChecks().size(),
                engine.violationEngine().recentAlerts().size(),
                tps,
                cfg.punishmentsEnabled() ? "ON" : "OFF",
                cfg.autoKickEnabled() ? "ON" : "OFF",
                cfg.kicksBeforeBan(),
                cfg.banOnKicksEnabled() ? "ON" : "OFF",
                plugin.viaStatusSummary()
        ));
    }

    private void handleReload(CommandSender sender) {
        try {
            plugin.reloadPluginConfig();
            sendPrefixed(sender, "&aConfiguration reloaded and validated successfully.");
        } catch (IllegalArgumentException ex) {
            sendPrefixed(sender, "&cReload rejected (invalid config.yml): &f" + ex.getMessage());
        } catch (Exception ex) {
            sendPrefixed(sender, "&cReload failed: &f" + ex.getMessage());
        }
    }

    private void handleAlerts(CommandSender sender, String[] args) {
        if ((args.length >= 2 && args[1].equalsIgnoreCase("recent")) || !(sender instanceof Player player)) {
            List<ViolationEvent> recent = engine.violationEngine().recentAlerts();
            if (recent.isEmpty()) {
                sendPrefixed(sender, "&7No alerts recorded.");
                return;
            }
            int start = Math.max(0, recent.size() - 5);
            for (int i = start; i < recent.size(); i++) {
                ViolationEvent v = recent.get(i);
                sendPrefixed(sender, String.format(
                        Locale.ROOT,
                        "&f%s &8| &b%s%s &8| &eVL=%.2f &8| &7conf=%.2f &8| &7%s",
                        v.playerName(),
                        v.checkName(),
                        v.experimental() ? " [EXP]" : "",
                        v.totalViolationLevel(),
                        v.confidence(),
                        v.evidence()
                ));
            }
            return;
        }
        boolean enabled = alertManager.toggleAlerts(player.getUniqueId());
        sendPrefixed(sender, "&7Live staff alerts " + (enabled ? "&aENABLED" : "&cDISABLED") + "&7.");
    }

    private void handleChecks(CommandSender sender, String[] args) {
        if (args.length == 1) {
            PaperConfig cfg = plugin.paperConfig();
            Map<CheckCategory, List<Check>> grouped = new EnumMap<>(CheckCategory.class);
            for (Check check : engine.registeredChecks()) {
                grouped.computeIfAbsent(check.category(), k -> new ArrayList<>()).add(check);
            }
            sendPrefixed(sender, "&bRegistered Checks:");
            for (Map.Entry<CheckCategory, List<Check>> entry : grouped.entrySet()) {
                sender.sendMessage(PaperConfig.deserializeLegacy("&8- &b" + entry.getKey().name() + ":", null));
                for (Check check : entry.getValue()) {
                    CheckConfig cc = engine.config().checkConfig(check.name());
                    boolean exp = check.isExperimental() || cc.experimental();
                    String line = String.format(
                            Locale.ROOT,
                            "  &7%s &8[%s&8] &7max-vl=%.1f punish=%s%s",
                            check.name(),
                            cc.enabled() ? "&aENABLED" : "&cDISABLED",
                            cc.maxVl(),
                            cfg.punishMode(check.name()),
                            exp ? " &e[EXP]" : ""
                    );
                    sender.sendMessage(PaperConfig.deserializeLegacy(line, null));
                }
            }
            return;
        }
        if (args.length >= 3) {
            String checkName = args[1];
            boolean enable = args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("true");
            engine.updateConfig(engine.config().withCheckEnabled(checkName, enable));
            sendPrefixed(sender, "&7Check &b" + checkName + " &7-> " + (enable ? "&aENABLED" : "&cDISABLED"));
            return;
        }
        sendPrefixed(sender, "&7Usage: &f/perfectac checks [checkId] [on|off]");
    }

    private void handleKicks(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sendPrefixed(sender, "&7Usage: &f/perfectac kicks <player>");
            return;
        }
        TargetRef target = resolveTarget(args[1]);
        if (target == null) {
            sendPrefixed(sender, "&cUnknown player: &f" + args[1]);
            return;
        }
        PunishmentManager.KickRecord rec = punishmentManager.getKickRecord(target.uuid());
        int kicks = rec != null ? rec.kicks() : 0;
        int maxKicks = plugin.paperConfig().kicksBeforeBan();
        String details = rec != null
                ? " &8(&7Last: &b" + rec.lastCheck() + " &7at " + rec.lastTimestamp() + "&8)"
                : "";
        sendPrefixed(sender, String.format(
                Locale.ROOT,
                "&f%s &7kicks: &e%d&7/%d%s",
                target.name(),
                kicks,
                maxKicks,
                details
        ));
    }

    private void handleResetKicks(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sendPrefixed(sender, "&7Usage: &f/perfectac resetkicks <player>");
            return;
        }
        TargetRef target = resolveTarget(args[1]);
        if (target == null) {
            sendPrefixed(sender, "&cUnknown player: &f" + args[1]);
            return;
        }
        punishmentManager.resetKicks(target.uuid());
        plugin.getLogger().info("[PerfectAC] " + sender.getName() + " reset kick count for " + target.name() + " (" + target.uuid() + ")");
        sendPrefixed(sender, "&aReset kick count to 0 for &f" + target.name() + "&a.");
    }

    private void handleProfile(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sendPrefixed(sender, "&7Usage: &f/perfectac profile <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sendPrefixed(sender, "&cPlayer not online: &f" + args[1]);
            return;
        }
        PlayerProfileSnapshot snap = engine.profileSnapshot(target.getUniqueId(), target.getName());
        int protocol = plugin.environmentSampler() != null
                ? plugin.environmentSampler().clientProtocolVersion(target.getUniqueId())
                : -1;
        int kicks = punishmentManager.getKicks(target.getUniqueId());
        sendPrefixed(sender, String.format(
                Locale.ROOT,
                "&f%s &8| &7Proto=&b%d &8| &7RTT=&b%.1fms &8(&7jitter=%.1fms&8) | &7AirTicks=&b%d &8| &7CPS=&b%d &8| &7Kicks=&e%d",
                snap.playerName(), protocol, snap.estimatedRttMs(), snap.jitterMs(),
                snap.airTicks(), snap.recentClicksPerSecond(), kicks
        ));
        String correlation = engine.correlator().explainPlayer(target.getUniqueId(), System.nanoTime());
        sendPrefixed(sender, "&7Correlation: &b" + correlation);
        for (Map.Entry<String, Double> e : snap.checkViolationLevels().entrySet()) {
            sender.sendMessage(PaperConfig.deserializeLegacy(
                    String.format(Locale.ROOT, "  &8- &b%s&7: VL=&e%.2f", e.getKey(), e.getValue()),
                    null
            ));
        }
    }

    private void handleExport(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sendPrefixed(sender, "&7Usage: &f/perfectac export <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sendPrefixed(sender, "&cPlayer not online: &f" + args[1]);
            return;
        }
        PlayerProfileSnapshot snap = engine.profileSnapshot(target.getUniqueId(), target.getName());
        List<ViolationEvent> playerAlerts = engine.violationEngine().recentAlerts().stream()
                .filter(a -> a.playerId().equals(target.getUniqueId()))
                .toList();
        String json = DebugSnapshot.toJson(snap, playerAlerts);
        try {
            Path exportsDir = plugin.getDataFolder().toPath().resolve("exports").normalize();
            Files.createDirectories(exportsDir);
            String safeName = target.getUniqueId() + ".json";
            Path out = exportsDir.resolve(safeName).normalize();
            if (!out.startsWith(exportsDir)) {
                sendPrefixed(sender, "&cInvalid export path.");
                return;
            }
            Files.writeString(out, json, StandardCharsets.UTF_8);
            sendPrefixed(sender, "&aExported snapshot to &f" + out.getFileName());
        } catch (IOException ex) {
            sendPrefixed(sender, "&cExport failed: &f" + ex.getMessage());
        }
    }

    private void handleAutoKick(CommandSender sender, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("status")) {
            boolean current = plugin.paperConfig().autoKickEnabled();
            sendPrefixed(sender, "&7Auto-kick is currently " + (current ? "&aENABLED" : "&cDISABLED") + "&7. Usage: &f/perfectac autokick <on|off>");
            return;
        }
        String arg = args[1].toLowerCase(Locale.ROOT);
        if (arg.equals("on") || arg.equals("true") || arg.equals("enable")) {
            plugin.setAutoKickEnabled(true);
            sendPrefixed(sender, "&7Auto-kick &aENABLED &8(&7persisted to config.yml&8)");
        } else if (arg.equals("off") || arg.equals("false") || arg.equals("disable")) {
            plugin.setAutoKickEnabled(false);
            sendPrefixed(sender, "&7Auto-kick &cDISABLED &8(&7alerts and setbacks remain active; persisted to config.yml&8)");
        } else {
            sendPrefixed(sender, "&7Usage: &f/perfectac autokick <on|off|status>");
        }
    }

    private void handleAutoBan(CommandSender sender, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("status")) {
            PaperConfig cfg = plugin.paperConfig();
            sendPrefixed(sender, "&7" + cfg.kicksBeforeBan() + "-kick auto-ban is currently "
                    + (cfg.banOnKicksEnabled() ? "&aENABLED" : "&cDISABLED") + "&7. Usage: &f/perfectac autoban <on|off>");
            return;
        }
        String arg = args[1].toLowerCase(Locale.ROOT);
        int threshold = plugin.paperConfig().kicksBeforeBan();
        if (arg.equals("on") || arg.equals("true") || arg.equals("enable")) {
            plugin.setBanOnKicksEnabled(true);
            sendPrefixed(sender, "&7" + threshold + "-kick auto-ban &aENABLED &8(&7persisted to config.yml&8)");
        } else if (arg.equals("off") || arg.equals("false") || arg.equals("disable")) {
            plugin.setBanOnKicksEnabled(false);
            sendPrefixed(sender, "&7" + threshold + "-kick auto-ban &cDISABLED &8(&7kicks still tracked without banning; persisted to config.yml&8)");
        } else {
            sendPrefixed(sender, "&7Usage: &f/perfectac autoban <on|off|status>");
        }
    }

    private boolean hasPerm(CommandSender sender, String node) {
        if (sender.hasPermission(node) || sender.hasPermission("perfectanticheat.admin")) {
            return true;
        }
        sendPrefixed(sender, "&cMissing permission: &f" + node);
        return false;
    }

    private void sendUsage(CommandSender sender) {
        sendPrefixed(sender, "&7Usage: &f/perfectac <reload|alerts|checks|kicks|resetkicks|profile|status|export|autokick|autoban>");
    }

    private void sendPrefixed(CommandSender sender, String message) {
        String prefix = plugin.paperConfig() != null ? plugin.paperConfig().prefix() : "&8[&bPerfectAC&8]&r ";
        Component comp = PaperConfig.deserializeLegacy(prefix + message, null);
        sender.sendMessage(comp);
    }

    private record TargetRef(UUID uuid, String name) {
    }

    private static TargetRef resolveTarget(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return new TargetRef(online.getUniqueId(), online.getName());
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) {
            String resolvedName = cached.getName() != null ? cached.getName() : name;
            return new TargetRef(cached.getUniqueId(), resolvedName);
        }
        try {
            UUID uuid = UUID.fromString(name);
            return new TargetRef(uuid, name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
