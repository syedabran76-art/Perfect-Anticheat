package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.PlayerProfileSnapshot;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import com.narostudios.perfectanticheat.core.PacketEngine;
import com.narostudios.perfectanticheat.core.replay.DebugSnapshot;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Administrative command handler for /perfectac.
 */
public final class PerfectAcCommand implements BasicCommand {
    private final PerfectAnticheatPlugin plugin;
    private final PacketEngine engine;

    public PerfectAcCommand(PerfectAnticheatPlugin plugin, PacketEngine engine) {
        this.plugin = plugin;
        this.engine = engine;
    }

    @Override
    public String permission() {
        return "perfectanticheat.admin";
    }

    @Override
    public void execute(CommandSourceStack stack, String[] args) {
        CommandSender sender = stack.getSender();
        if (!sender.hasPermission("perfectanticheat.admin")) {
            sender.sendMessage("[PerfectAC] Permission denied.");
            return;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage("[PerfectAC] Active players: " + engine.stateEngine().activePlayerCount()
                    + " | Checks: " + engine.registeredChecks().size()
                    + " | Recent alerts: " + engine.violationEngine().recentAlerts().size()
                    + " | " + plugin.viaStatusSummary());
            return;
        }
        if (args[0].equalsIgnoreCase("alerts")) {
            List<ViolationEvent> recent = engine.violationEngine().recentAlerts();
            if (recent.isEmpty()) {
                sender.sendMessage("[PerfectAC] No alerts recorded.");
                return;
            }
            int start = Math.max(0, recent.size() - 5);
            for (int i = start; i < recent.size(); i++) {
                ViolationEvent v = recent.get(i);
                sender.sendMessage(String.format("[PerfectAC] %s | %s | VL=%.2f | conf=%.2f | %s",
                        v.playerName(), v.checkName(), v.totalViolationLevel(), v.confidence(), v.evidence()));
            }
            return;
        }
        if (args[0].equalsIgnoreCase("profile") && args.length >= 2) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage("[PerfectAC] Player not online: " + args[1]);
                return;
            }
            PlayerProfileSnapshot snap = engine.profileSnapshot(target.getUniqueId(), target.getName());
            int protocol = plugin.environmentSampler() != null
                    ? plugin.environmentSampler().clientProtocolVersion(target.getUniqueId())
                    : -1;
            sender.sendMessage(String.format("[PerfectAC] %s | Protocol=%d | RTT=%.1fms (jitter=%.1fms) | AirTicks=%d | CPS=%d",
                    snap.playerName(), protocol, snap.estimatedRttMs(), snap.jitterMs(), snap.airTicks(), snap.recentClicksPerSecond()));
            for (Map.Entry<String, Double> e : snap.checkViolationLevels().entrySet()) {
                sender.sendMessage("  - " + e.getKey() + ": VL=" + String.format("%.2f", e.getValue()));
            }
            return;
        }
        if (args[0].equalsIgnoreCase("check") && args.length >= 3) {
            String checkName = args[1];
            boolean enable = args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("true");
            engine.updateConfig(engine.config().withCheckEnabled(checkName, enable));
            sender.sendMessage("[PerfectAC] Check " + checkName + " -> " + (enable ? "ENABLED" : "DISABLED"));
            return;
        }
        if (args[0].equalsIgnoreCase("export") && args.length >= 2) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage("[PerfectAC] Player not online: " + args[1]);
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
                    sender.sendMessage("[PerfectAC] Invalid export path.");
                    return;
                }
                Files.writeString(out, json, StandardCharsets.UTF_8);
                sender.sendMessage("[PerfectAC] Exported snapshot to " + out.getFileName());
            } catch (IOException ex) {
                sender.sendMessage("[PerfectAC] Export failed: " + ex.getMessage());
            }
            return;
        }
        sender.sendMessage("[PerfectAC] Usage: /perfectac <status|alerts|profile <player>|check <name> <on|off>|export <player>>");
    }
}
