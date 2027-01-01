package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.CheckConfig;
import com.narostudios.perfectanticheat.core.config.AnticheatConfig;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable Paper configuration snapshot parsed from config.yml, including validation,
 * core AnticheatConfig mapping, and Adventure LegacyComponentSerializer formatting.
 */
public final class PaperConfig {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final String prefix;
    private final boolean terminalLogoEnabled;
    private final boolean chatBannerEnabled;
    private final boolean chatBannerOnEnable;
    private final boolean chatBannerOnJoin;
    private final long chatBannerDelayTicks;
    private final String chatBannerMessage;

    private final boolean alertsEnabledByDefault;
    private final boolean consoleAlerts;
    private final double alertsMinConfidence;
    private final String alertsFormat;
    private final boolean alertsClickableProfile;

    private final boolean punishmentsEnabled;
    private final boolean autoKickEnabled;
    private final boolean banOnKicksEnabled;
    private final double minCorrelatedConfidence;
    private final int minCorrelatedSignals;
    private final boolean allowExperimentalPunish;
    private final int kicksBeforeBan;
    private final boolean resetKicksOnBan;
    private final String kickMessage;
    private final String banCommand;
    private final String banReason;
    private final boolean broadcastKickEnabled;
    private final boolean broadcastKickStaffOnly;
    private final String broadcastKickMessage;
    private final boolean broadcastBanEnabled;
    private final boolean broadcastBanStaffOnly;
    private final String broadcastBanMessage;

    private final double maxPunishPingMs;
    private final boolean tpsProtectionEnabled;
    private final double minTpsForPunish;

    private final Map<String, String> punishModes;
    private final AnticheatConfig coreConfig;

    private PaperConfig(
            String prefix,
            boolean terminalLogoEnabled,
            boolean chatBannerEnabled,
            boolean chatBannerOnEnable,
            boolean chatBannerOnJoin,
            long chatBannerDelayTicks,
            String chatBannerMessage,
            boolean alertsEnabledByDefault,
            boolean consoleAlerts,
            double alertsMinConfidence,
            String alertsFormat,
            boolean alertsClickableProfile,
            boolean punishmentsEnabled,
            boolean autoKickEnabled,
            boolean banOnKicksEnabled,
            double minCorrelatedConfidence,
            int minCorrelatedSignals,
            boolean allowExperimentalPunish,
            int kicksBeforeBan,
            boolean resetKicksOnBan,
            String kickMessage,
            String banCommand,
            String banReason,
            boolean broadcastKickEnabled,
            boolean broadcastKickStaffOnly,
            String broadcastKickMessage,
            boolean broadcastBanEnabled,
            boolean broadcastBanStaffOnly,
            String broadcastBanMessage,
            double maxPunishPingMs,
            boolean tpsProtectionEnabled,
            double minTpsForPunish,
            Map<String, String> punishModes,
            AnticheatConfig coreConfig
    ) {
        this.prefix = prefix;
        this.terminalLogoEnabled = terminalLogoEnabled;
        this.chatBannerEnabled = chatBannerEnabled;
        this.chatBannerOnEnable = chatBannerOnEnable;
        this.chatBannerOnJoin = chatBannerOnJoin;
        this.chatBannerDelayTicks = chatBannerDelayTicks;
        this.chatBannerMessage = chatBannerMessage;
        this.alertsEnabledByDefault = alertsEnabledByDefault;
        this.consoleAlerts = consoleAlerts;
        this.alertsMinConfidence = alertsMinConfidence;
        this.alertsFormat = alertsFormat;
        this.alertsClickableProfile = alertsClickableProfile;
        this.punishmentsEnabled = punishmentsEnabled;
        this.autoKickEnabled = autoKickEnabled;
        this.banOnKicksEnabled = banOnKicksEnabled;
        this.minCorrelatedConfidence = minCorrelatedConfidence;
        this.minCorrelatedSignals = minCorrelatedSignals;
        this.allowExperimentalPunish = allowExperimentalPunish;
        this.kicksBeforeBan = kicksBeforeBan;
        this.resetKicksOnBan = resetKicksOnBan;
        this.kickMessage = kickMessage;
        this.banCommand = banCommand;
        this.banReason = banReason;
        this.broadcastKickEnabled = broadcastKickEnabled;
        this.broadcastKickStaffOnly = broadcastKickStaffOnly;
        this.broadcastKickMessage = broadcastKickMessage;
        this.broadcastBanEnabled = broadcastBanEnabled;
        this.broadcastBanStaffOnly = broadcastBanStaffOnly;
        this.broadcastBanMessage = broadcastBanMessage;
        this.maxPunishPingMs = maxPunishPingMs;
        this.tpsProtectionEnabled = tpsProtectionEnabled;
        this.minTpsForPunish = minTpsForPunish;
        this.punishModes = Map.copyOf(punishModes);
        this.coreConfig = coreConfig;
    }

    public static PaperConfig fromYaml(FileConfiguration cfg) {
        String prefix = cfg.getString("prefix", "&8[&bPerfectAC&8]&r ");
        boolean terminalLogo = cfg.getBoolean("terminal-logo.enabled", true);

        boolean bannerEnabled = cfg.getBoolean("chat-protection-banner.enabled", true);
        boolean bannerOnEnable = cfg.getBoolean("chat-protection-banner.on-enable", true);
        boolean bannerOnJoin = cfg.getBoolean("chat-protection-banner.on-join", true);
        long bannerDelay = Math.max(0L, cfg.getLong("chat-protection-banner.delay-ticks", 20L));
        String bannerMsg;
        if (cfg.isList("chat-protection-banner.message")) {
            List<String> lines = cfg.getStringList("chat-protection-banner.message");
            bannerMsg = String.join("\n", lines);
        } else {
            bannerMsg = cfg.getString(
                    "chat-protection-banner.message",
                    "&8[&bPerfectAC&8] &fThis server is protected by &bPerfect Anticheat &7(NARO STUDIOS)"
            );
        }

        boolean alertsDefault = cfg.getBoolean("alerts.enabled-by-default", true);
        boolean consoleAlerts = cfg.getBoolean("alerts.console-alerts", true);
        double alertsMinConf = cfg.getDouble("alerts.min-confidence", 0.55);
        requireFiniteRange(alertsMinConf, 0.0, 1.0, "alerts.min-confidence");
        String alertsFormat = cfg.getString(
                "alerts.format",
                "{prefix}&f{player} &7failed &b{check}{exp} &8(&eVL {vl}&7/{max_vl} &8| &7Conf {confidence}% &8| &7{ping}ms &8| &7TPS {tps}&8)"
        );
        if (alertsFormat.isBlank()) {
            throw new IllegalArgumentException("alerts.format must not be blank");
        }
        boolean clickableProfile = cfg.getBoolean("alerts.clickable-profile", true);

        boolean punishEnabled = cfg.getBoolean("punishments.enabled", true);
        boolean autoKickEnabled = cfg.getBoolean("punishments.auto-kick.enabled", true);
        boolean banOnKicksEnabled = cfg.getBoolean("punishments.ban-on-kicks.enabled", true);
        double minCorrConf = cfg.getDouble("punishments.min-correlated-confidence", 0.70);
        requireFiniteRange(minCorrConf, 0.0, 1.0, "punishments.min-correlated-confidence");
        int minCorrSignals = cfg.getInt("punishments.min-correlated-signals", 2);
        if (minCorrSignals < 1) {
            throw new IllegalArgumentException("punishments.min-correlated-signals must be >= 1");
        }
        boolean allowExpPunish = cfg.getBoolean("punishments.allow-experimental-punish", false);
        int kicksBeforeBan = cfg.getInt("punishments.kicks-before-ban", 3);
        if (kicksBeforeBan < 0) {
            throw new IllegalArgumentException("punishments.kicks-before-ban must be >= 0");
        }
        boolean resetKicksOnBan = cfg.getBoolean("punishments.reset-kicks-on-ban", true);
        String kickMessage = cfg.getString(
                "punishments.kick-message",
                "&8[&bPerfectAC&8]\n&cDisconnected by Perfect Anticheat\n\n&7Reason: &f{reason}\n&7Check: &b{check} &8(&7VL {vl}&8)\n&7Kick: &e{kicks}&7/{kicks_before_ban}\n\n&8NARO STUDIOS // Server Protection"
        );
        String banCommand = cfg.getString("punishments.ban-command", "ban {player} {reason}");
        String banReason = cfg.getString("punishments.ban-reason", "[PerfectAC] Unfair Advantage ({check} | VL {vl})");

        boolean broadcastKickEnabled = cfg.getBoolean("punishments.broadcast-kick.enabled", true);
        boolean broadcastKickStaffOnly = cfg.getBoolean("punishments.broadcast-kick.staff-only", false);
        String broadcastKickMessage = cfg.getString(
                "punishments.broadcast-kick.message",
                "{prefix}&f{player} &7was kicked for &c{check} &8(&e{kicks}&7/{kicks_before_ban}&8)"
        );

        boolean broadcastBanEnabled = cfg.getBoolean("punishments.broadcast-ban.enabled", true);
        boolean broadcastBanStaffOnly = cfg.getBoolean("punishments.broadcast-ban.staff-only", false);
        String broadcastBanMessage = cfg.getString(
                "punishments.broadcast-ban.message",
                "{prefix}&f{player} &4was banned &7for &c{check} &8(&7Unfair Advantage&8)"
        );

        double maxCompensationMs = cfg.getDouble("protections.latency-compensation.max-compensation-ms", 350.0);
        requireFiniteMin(maxCompensationMs, 0.0, "protections.latency-compensation.max-compensation-ms");
        double maxPunishPingMs = cfg.getDouble("protections.latency-compensation.max-punish-ping-ms", 450.0);
        requireFiniteMin(maxPunishPingMs, 0.0, "protections.latency-compensation.max-punish-ping-ms");

        boolean tpsProtEnabled = cfg.getBoolean("protections.tps-protection.enabled", true);
        double minTpsForPunish = cfg.getDouble("protections.tps-protection.min-tps-for-punish", 18.0);
        requireFiniteRange(minTpsForPunish, 1.0, 20.0, "protections.tps-protection.min-tps-for-punish");

        int replayCapacity = cfg.getInt("diagnostics.replay-buffer-capacity", 256);
        if (replayCapacity < 16) {
            throw new IllegalArgumentException("diagnostics.replay-buffer-capacity must be >= 16");
        }
        boolean debugMode = cfg.getBoolean("diagnostics.debug-mode", false);

        AnticheatConfig defaults = AnticheatConfig.defaults();
        double maxSpeed = defaults.maxHorizontalSpeedPerTick();
        double maxReach = defaults.maxReachBlocks();
        int maxCps = defaults.maxClicksPerSecond();
        double vlDecaySum = 0.0;
        int vlDecayCount = 0;

        Set<String> disabledChecks = new HashSet<>();
        Map<String, CheckConfig> checkConfigs = new HashMap<>();
        Map<String, String> punishModes = new HashMap<>();

        ConfigurationSection checksRoot = cfg.getConfigurationSection("checks");
        if (checksRoot != null) {
            for (String categoryKey : checksRoot.getKeys(false)) {
                ConfigurationSection catSec = checksRoot.getConfigurationSection(categoryKey);
                if (catSec == null) {
                    continue;
                }
                for (String checkKey : catSec.getKeys(false)) {
                    ConfigurationSection cSec = catSec.getConfigurationSection(checkKey);
                    if (cSec == null) {
                        continue;
                    }
                    String checkId = cSec.getString("check-id", "");
                    if (checkId.isBlank()) {
                        continue;
                    }
                    boolean enabled = cSec.getBoolean("enabled", true);
                    double maxVl = cSec.getDouble("max-vl", 10.0);
                    if (!Double.isFinite(maxVl) || maxVl <= 0.0) {
                        throw new IllegalArgumentException("checks." + categoryKey + "." + checkKey + ".max-vl must be finite > 0.0");
                    }
                    boolean setback = cSec.getBoolean("setback", true);
                    boolean experimental = cSec.getBoolean("experimental", false);
                    double vlDecay = cSec.getDouble("vl-decay", defaults.violationDecayPerSecond());
                    requireFiniteMin(vlDecay, 0.0, "checks." + categoryKey + "." + checkKey + ".vl-decay");
                    vlDecaySum += vlDecay;
                    vlDecayCount++;

                    String punishMode = cSec.getString("punish", "kick").toLowerCase(Locale.ROOT);
                    if (!punishMode.equals("kick") && !punishMode.equals("ban") && !punishMode.equals("none")) {
                        throw new IllegalArgumentException("checks." + categoryKey + "." + checkKey + ".punish must be kick, ban, or none");
                    }
                    punishModes.put(checkId, punishMode);
                    checkConfigs.put(checkId, new CheckConfig(enabled, experimental, setback, maxVl));
                    if (!enabled) {
                        disabledChecks.add(checkId);
                    }

                    if (cSec.contains("max-reach-blocks")) {
                        maxReach = cSec.getDouble("max-reach-blocks", maxReach);
                        requireFiniteMin(maxReach, 0.1, "checks." + categoryKey + "." + checkKey + ".max-reach-blocks");
                    }
                    if (cSec.contains("max-cps")) {
                        maxCps = cSec.getInt("max-cps", maxCps);
                        if (maxCps <= 0) {
                            throw new IllegalArgumentException("checks." + categoryKey + "." + checkKey + ".max-cps must be > 0");
                        }
                    }
                    if (cSec.contains("max-horizontal-speed-per-tick")) {
                        maxSpeed = cSec.getDouble("max-horizontal-speed-per-tick", maxSpeed);
                        requireFiniteMin(maxSpeed, 0.05, "checks." + categoryKey + "." + checkKey + ".max-horizontal-speed-per-tick");
                    }
                }
            }
        }

        double effectiveDecay = vlDecayCount > 0 ? (vlDecaySum / vlDecayCount) : defaults.violationDecayPerSecond();
        AnticheatConfig core = new AnticheatConfig(
                maxSpeed,
                maxReach,
                maxCompensationMs,
                effectiveDecay,
                defaults.alertThreshold(),
                minCorrConf,
                maxCps,
                replayCapacity,
                debugMode,
                disabledChecks,
                checkConfigs
        );

        return new PaperConfig(
                prefix,
                terminalLogo,
                bannerEnabled,
                bannerOnEnable,
                bannerOnJoin,
                bannerDelay,
                bannerMsg,
                alertsDefault,
                consoleAlerts,
                alertsMinConf,
                alertsFormat,
                clickableProfile,
                punishEnabled,
                autoKickEnabled,
                banOnKicksEnabled,
                minCorrConf,
                minCorrSignals,
                allowExpPunish,
                kicksBeforeBan,
                resetKicksOnBan,
                kickMessage,
                banCommand,
                banReason,
                broadcastKickEnabled,
                broadcastKickStaffOnly,
                broadcastKickMessage,
                broadcastBanEnabled,
                broadcastBanStaffOnly,
                broadcastBanMessage,
                maxPunishPingMs,
                tpsProtEnabled,
                minTpsForPunish,
                punishModes,
                core
        );
    }

    public static Component deserializeLegacy(String template, Map<String, String> placeholders) {
        Component comp = LEGACY.deserialize(template == null ? "" : template);
        if (placeholders == null || placeholders.isEmpty()) {
            return comp;
        }
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue() == null ? "" : entry.getValue();
            if ("{prefix}".equals(key)) {
                Component prefixComp = LEGACY.deserialize(val);
                comp = comp.replaceText(TextReplacementConfig.builder()
                        .matchLiteral(key)
                        .replacement(prefixComp)
                        .build());
            } else {
                comp = comp.replaceText(TextReplacementConfig.builder()
                        .matchLiteral(key)
                        .replacement(val)
                        .build());
            }
        }
        return comp;
    }

    private static void requireFiniteRange(double value, double min, double max, String path) {
        if (!Double.isFinite(value) || value < min || value > max) {
            throw new IllegalArgumentException(path + " must be finite within [" + min + ", " + max + "]");
        }
    }

    private static void requireFiniteMin(double value, double min, String path) {
        if (!Double.isFinite(value) || value < min) {
            throw new IllegalArgumentException(path + " must be finite >= " + min);
        }
    }

    public String prefix() { return prefix; }
    public boolean terminalLogoEnabled() { return terminalLogoEnabled; }
    public boolean chatBannerEnabled() { return chatBannerEnabled; }
    public boolean chatBannerOnEnable() { return chatBannerOnEnable; }
    public boolean chatBannerOnJoin() { return chatBannerOnJoin; }
    public long chatBannerDelayTicks() { return chatBannerDelayTicks; }
    public String chatBannerMessage() { return chatBannerMessage; }

    public boolean alertsEnabledByDefault() { return alertsEnabledByDefault; }
    public boolean consoleAlerts() { return consoleAlerts; }
    public double alertsMinConfidence() { return alertsMinConfidence; }
    public String alertsFormat() { return alertsFormat; }
    public boolean alertsClickableProfile() { return alertsClickableProfile; }

    public boolean punishmentsEnabled() { return punishmentsEnabled; }
    public boolean autoKickEnabled() { return autoKickEnabled; }
    public boolean banOnKicksEnabled() { return banOnKicksEnabled; }
    public double minCorrelatedConfidence() { return minCorrelatedConfidence; }
    public int minCorrelatedSignals() { return minCorrelatedSignals; }

    public PaperConfig withAutoKickEnabled(boolean enabled) {
        return new PaperConfig(
                prefix, terminalLogoEnabled,
                chatBannerEnabled, chatBannerOnEnable, chatBannerOnJoin, chatBannerDelayTicks, chatBannerMessage,
                alertsEnabledByDefault, consoleAlerts, alertsMinConfidence, alertsFormat, alertsClickableProfile,
                punishmentsEnabled, enabled, banOnKicksEnabled,
                minCorrelatedConfidence, minCorrelatedSignals, allowExperimentalPunish, kicksBeforeBan, resetKicksOnBan,
                kickMessage, banCommand, banReason,
                broadcastKickEnabled, broadcastKickStaffOnly, broadcastKickMessage,
                broadcastBanEnabled, broadcastBanStaffOnly, broadcastBanMessage,
                maxPunishPingMs, tpsProtectionEnabled, minTpsForPunish,
                punishModes, coreConfig
        );
    }

    public PaperConfig withBanOnKicksEnabled(boolean enabled) {
        return new PaperConfig(
                prefix, terminalLogoEnabled,
                chatBannerEnabled, chatBannerOnEnable, chatBannerOnJoin, chatBannerDelayTicks, chatBannerMessage,
                alertsEnabledByDefault, consoleAlerts, alertsMinConfidence, alertsFormat, alertsClickableProfile,
                punishmentsEnabled, autoKickEnabled, enabled,
                minCorrelatedConfidence, minCorrelatedSignals, allowExperimentalPunish, kicksBeforeBan, resetKicksOnBan,
                kickMessage, banCommand, banReason,
                broadcastKickEnabled, broadcastKickStaffOnly, broadcastKickMessage,
                broadcastBanEnabled, broadcastBanStaffOnly, broadcastBanMessage,
                maxPunishPingMs, tpsProtectionEnabled, minTpsForPunish,
                punishModes, coreConfig
        );
    }

    public PaperConfig withMinCorrelatedSignals(int signals) {
        if (signals < 1) {
            throw new IllegalArgumentException("punishments.min-correlated-signals must be >= 1");
        }
        return new PaperConfig(
                prefix, terminalLogoEnabled,
                chatBannerEnabled, chatBannerOnEnable, chatBannerOnJoin, chatBannerDelayTicks, chatBannerMessage,
                alertsEnabledByDefault, consoleAlerts, alertsMinConfidence, alertsFormat, alertsClickableProfile,
                punishmentsEnabled, autoKickEnabled, banOnKicksEnabled,
                minCorrelatedConfidence, signals, allowExperimentalPunish, kicksBeforeBan, resetKicksOnBan,
                kickMessage, banCommand, banReason,
                broadcastKickEnabled, broadcastKickStaffOnly, broadcastKickMessage,
                broadcastBanEnabled, broadcastBanStaffOnly, broadcastBanMessage,
                maxPunishPingMs, tpsProtectionEnabled, minTpsForPunish,
                punishModes, coreConfig
        );
    }
    public boolean allowExperimentalPunish() { return allowExperimentalPunish; }
    public int kicksBeforeBan() { return kicksBeforeBan; }
    public boolean resetKicksOnBan() { return resetKicksOnBan; }
    public String kickMessage() { return kickMessage; }
    public String banCommand() { return banCommand; }
    public String banReason() { return banReason; }
    public boolean broadcastKickEnabled() { return broadcastKickEnabled; }
    public boolean broadcastKickStaffOnly() { return broadcastKickStaffOnly; }
    public String broadcastKickMessage() { return broadcastKickMessage; }
    public boolean broadcastBanEnabled() { return broadcastBanEnabled; }
    public boolean broadcastBanStaffOnly() { return broadcastBanStaffOnly; }
    public String broadcastBanMessage() { return broadcastBanMessage; }

    public double maxPunishPingMs() { return maxPunishPingMs; }
    public boolean tpsProtectionEnabled() { return tpsProtectionEnabled; }
    public double minTpsForPunish() { return minTpsForPunish; }

    public String punishMode(String checkId) {
        return punishModes.getOrDefault(checkId, "kick");
    }

    public AnticheatConfig coreConfig() { return coreConfig; }
}
