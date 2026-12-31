package com.narostudios.perfectanticheat.paper;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.narostudios.perfectanticheat.core.PacketEngine;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

/**
 * Paper & Folia entrypoint integrating PacketEvents, YAML config, branding, punishments, and commands.
 */
public final class PerfectAnticheatPlugin extends JavaPlugin implements Listener {
    private volatile PaperConfig paperConfig;
    private PacketEngine packetEngine;
    private PaperEnvironmentSampler environmentSampler;
    private AlertManager alertManager;
    private PunishmentManager punishmentManager;
    private PacketListenerCommon packetListener;

    private boolean viaVersionEnabled;
    private boolean viaBackwardsEnabled;
    private boolean viaRewindEnabled;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadConfig();
        try {
            this.paperConfig = PaperConfig.fromYaml(getConfig());
        } catch (IllegalArgumentException ex) {
            getLogger().warning("Invalid config.yml on startup (" + ex.getMessage() + "), using defaults.");
            this.paperConfig = PaperConfig.fromYaml(new org.bukkit.configuration.file.YamlConfiguration());
        }

        this.packetEngine = new PacketEngine(paperConfig.coreConfig());
        this.environmentSampler = new PaperEnvironmentSampler(this);
        this.alertManager = new AlertManager(this, paperConfig);
        this.punishmentManager = new PunishmentManager(this, paperConfig);

        var pm = getServer().getPluginManager();
        this.viaVersionEnabled = pm.isPluginEnabled("ViaVersion");
        this.viaBackwardsEnabled = pm.isPluginEnabled("ViaBackwards");
        this.viaRewindEnabled = pm.isPluginEnabled("ViaRewind");

        pm.registerEvents(this, this);
        pm.registerEvents(environmentSampler, this);
        environmentSampler.startAllOnline();

        getLifecycleManager().registerEventHandler(
                LifecycleEvents.COMMANDS,
                event -> event.registrar().register(
                        "perfectac",
                        "Perfect Anticheat administrative diagnostics and configuration.",
                        List.of("pac", "ac"),
                        new PerfectAcCommand(this, packetEngine, alertManager, punishmentManager)
                )
        );

        PacketEventsBridge bridge = new PacketEventsBridge(
                packetEngine,
                environmentSampler,
                alertManager,
                punishmentManager
        );
        this.packetListener = PacketEvents.getAPI().getEventManager().registerListener(bridge);

        if (paperConfig.terminalLogoEnabled()) {
            printTerminalLogo();
        }
        if (paperConfig.chatBannerEnabled() && paperConfig.chatBannerOnEnable()) {
            Component banner = PaperConfig.deserializeLegacy(paperConfig.chatBannerMessage(), null);
            Bukkit.getConsoleSender().sendMessage(banner);
        }
    }

    @Override
    public void onDisable() {
        if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
        }
        if (punishmentManager != null) {
            punishmentManager.saveSync();
        }
        if (environmentSampler != null) {
            environmentSampler.clearAll();
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        PaperConfig active = this.paperConfig;
        if (active == null || !active.chatBannerEnabled() || !active.chatBannerOnJoin()) {
            return;
        }
        Player player = event.getPlayer();
        Component banner = PaperConfig.deserializeLegacy(active.chatBannerMessage(), null);
        long delay = active.chatBannerDelayTicks();
        if (delay <= 0L) {
            player.getScheduler().run(this, task -> {
                if (player.isOnline()) {
                    player.sendMessage(banner);
                }
            }, null);
        } else {
            player.getScheduler().runDelayed(this, task -> {
                if (player.isOnline()) {
                    player.sendMessage(banner);
                }
            }, null, delay);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (environmentSampler != null) {
            environmentSampler.removePlayer(playerId);
            environmentSampler.removeEntityBounds(event.getPlayer().getEntityId());
        }
        if (packetEngine != null) {
            packetEngine.removePlayer(playerId);
        }
        if (punishmentManager != null) {
            punishmentManager.removeVolatilePlayer(playerId);
        }
        if (alertManager != null) {
            alertManager.removePlayer(playerId);
        }
    }

    public synchronized void reloadPluginConfig() {
        saveDefaultConfig();
        reloadConfig();
        PaperConfig next = PaperConfig.fromYaml(getConfig());
        this.paperConfig = next;
        this.packetEngine.updateConfig(next.coreConfig());
        this.alertManager.updateConfig(next);
        this.punishmentManager.updateConfig(next);
    }

    public synchronized void setAutoKickEnabled(boolean enabled) {
        PaperConfig next = this.paperConfig.withAutoKickEnabled(enabled);
        this.paperConfig = next;
        this.punishmentManager.updateConfig(next);
        getConfig().set("punishments.auto-kick.enabled", enabled);
        saveConfig();
    }

    public synchronized void setBanOnKicksEnabled(boolean enabled) {
        PaperConfig next = this.paperConfig.withBanOnKicksEnabled(enabled);
        this.paperConfig = next;
        this.punishmentManager.updateConfig(next);
        getConfig().set("punishments.ban-on-kicks.enabled", enabled);
        saveConfig();
    }

    private void printTerminalLogo() {
        String version = getPluginMeta().getVersion();
        String serverVersion = getServer().getName() + " " + getServer().getVersion();

        Plugin pePlugin = getServer().getPluginManager().getPlugin("packetevents");
        String peStatus = (pePlugin != null && pePlugin.isEnabled())
                ? "Hooked (v" + pePlugin.getPluginMeta().getVersion() + ")"
                : "Missing (Required)";

        Plugin viaPlugin = getServer().getPluginManager().getPlugin("ViaVersion");
        String viaStatus = (viaPlugin != null && viaPlugin.isEnabled())
                ? "Hooked (v" + viaPlugin.getPluginMeta().getVersion() + ")"
                : "Not Installed (Native Only)";

        String[] lines = new String[] {
                "+----------------------------------------------------------------------+",
                "|   .---.    ___  ___  ___  ___  ___   ___  _____                      |",
                "|  / / \\ \\  | _ \\| __|| _ \\| __|| __| / __||_   _|                     |",
                "| | | * | | |  _/| _| |   /| _| | _| | (__   | |                       |",
                "|  \\ \\_/ /  |_|  |___||_|_\\|_|  |___| \\___|  |_|                       |",
                "|   '._.'      _    _  _  _____  ___   ___  _  _  ___    _    _____    |",
                "|            /_\\  | \\| ||_   _||_ _| / __|| || || __|  /_\\  |_   _|    |",
                "|           / _ \\ | .` |  | |   | | | (__ | __ || _|  / _ \\   | |      |",
                "|          /_/ \\_\\|_|\\_|  |_|  |___| \\___||_||_||___|/_/ \\_\\  |_|      |",
                "|                                                                      |",
                "|  NARO STUDIOS  //  Forensic-Grade Minecraft Anticheat                |",
                "|  ------------------------------------------------------------------  |",
                "|  Version       : " + pad51(version) + " |",
                "|  Server        : " + pad51(serverVersion) + " |",
                "|  PacketEvents  : " + pad51(peStatus) + " |",
                "|  ViaVersion    : " + pad51(viaStatus) + " |",
                "+----------------------------------------------------------------------+"
        };
        for (String line : lines) {
            getLogger().info(line);
        }
    }

    private static String pad51(String value) {
        String safe = value == null ? "" : value;
        if (safe.length() > 51) {
            safe = safe.substring(0, 48) + "...";
        }
        return String.format("%-51s", safe);
    }

    public PaperConfig paperConfig() {
        return paperConfig;
    }

    public PacketEngine packetEngine() {
        return packetEngine;
    }

    public PaperEnvironmentSampler environmentSampler() {
        return environmentSampler;
    }

    public AlertManager alertManager() {
        return alertManager;
    }

    public PunishmentManager punishmentManager() {
        return punishmentManager;
    }

    public String viaStatusSummary() {
        return "ViaVersion=" + viaVersionEnabled
                + ", ViaBackwards=" + viaBackwardsEnabled
                + ", ViaRewind=" + viaRewindEnabled;
    }
}
