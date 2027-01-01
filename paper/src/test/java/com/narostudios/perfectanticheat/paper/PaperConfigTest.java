package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.CheckConfig;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaperConfigTest {

    private static YamlConfiguration loadBundledConfig() throws Exception {
        try (InputStream in = PaperConfigTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(in, "config.yml must be present in paper resources");
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    @Test
    void bundledConfigYamlIsValidAndContainsAllRequiredKeysAndThirteenChecks() throws Exception {
        YamlConfiguration yaml = loadBundledConfig();
        assertEquals(1, yaml.getInt("config-version"));

        PaperConfig cfg = PaperConfig.fromYaml(yaml);

        assertTrue(cfg.chatBannerEnabled());
        assertTrue(cfg.chatBannerOnEnable());
        assertTrue(cfg.chatBannerOnJoin());
        assertNotNull(cfg.chatBannerMessage());
        assertFalse(cfg.chatBannerMessage().isBlank(), "chat-protection-banner.message must be present and non-blank");

        assertTrue(cfg.punishmentsEnabled());
        assertEquals(3, cfg.kicksBeforeBan(), "punishments.kicks-before-ban must default to 3");
        assertTrue(cfg.autoKickEnabled(), "punishments.auto-kick.enabled must default to true");
        assertTrue(cfg.banOnKicksEnabled(), "punishments.ban-on-kicks.enabled must default to true");
        assertFalse(cfg.withAutoKickEnabled(false).autoKickEnabled());
        assertFalse(cfg.withBanOnKicksEnabled(false).banOnKicksEnabled());
        assertTrue(cfg.resetKicksOnBan());
        assertFalse(cfg.allowExperimentalPunish());
        assertEquals(0.70, cfg.minCorrelatedConfidence(), 1e-6);
        assertEquals(2, cfg.minCorrelatedSignals(), "punishments.min-correlated-signals must default to 2");
        assertEquals(450.0, cfg.maxPunishPingMs(), 1e-6);
        assertTrue(cfg.tpsProtectionEnabled());
        assertEquals(18.0, cfg.minTpsForPunish(), 1e-6);

        List<String> expectedChecks = List.of(
                "Combat.ReachAndAura",
                "Combat.AutoClicker",
                "Combat.Velocity",
                "Combat.Criticals",
                "Combat.AimAndGcd",
                "Combat.MaceAndSwap",
                "Movement.Fly",
                "Movement.Speed",
                "Movement.NoFallJesus",
                "Movement.NoSlow",
                "Movement.PhaseAndStep",
                "Movement.Vehicle",
                "Network.ProtocolSequence",
                "Network.TimingAnomaly",
                "Network.FakeLagAndBlink",
                "PlayerAction.ScaffoldAndInventory"
        );

        Map<String, CheckConfig> mapped = cfg.coreConfig().checkConfigs();
        assertEquals(16, mapped.size(), "All 16 checks must be configured in config.yml");
        for (String checkId : expectedChecks) {
            assertTrue(mapped.containsKey(checkId), "Missing check in config.yml: " + checkId);
            assertTrue(mapped.get(checkId).enabled(), "Check should be enabled by default: " + checkId);
        }

        assertTrue(mapped.get("Movement.NoSlow").experimental());
        assertEquals("none", cfg.punishMode("Movement.NoSlow"));
        assertTrue(mapped.get("Movement.PhaseAndStep").experimental());
        assertEquals("none", cfg.punishMode("Movement.PhaseAndStep"));
        assertTrue(mapped.get("Movement.Vehicle").experimental());
        assertEquals("none", cfg.punishMode("Movement.Vehicle"));
        assertTrue(mapped.get("Network.ProtocolSequence").experimental());
        assertFalse(mapped.get("Network.ProtocolSequence").setback());
        assertEquals("none", cfg.punishMode("Network.ProtocolSequence"));
        assertTrue(mapped.get("Network.TimingAnomaly").experimental());
        assertTrue(mapped.get("PlayerAction.ScaffoldAndInventory").experimental());
        assertFalse(mapped.get("Movement.Speed").experimental());
        assertFalse(mapped.get("Combat.AimAndGcd").experimental());
        assertFalse(mapped.get("Combat.MaceAndSwap").experimental());
        assertFalse(mapped.get("Network.FakeLagAndBlink").experimental());
        assertTrue(mapped.get("Network.FakeLagAndBlink").setback());
        assertFalse(mapped.get("Combat.AimAndGcd").setback());
        assertFalse(mapped.get("Combat.MaceAndSwap").setback());
        assertEquals(12.0, mapped.get("Combat.AimAndGcd").maxVl(), 1e-6);
        assertEquals(8.0, mapped.get("Combat.MaceAndSwap").maxVl(), 1e-6);
        assertEquals(10.0, mapped.get("Network.FakeLagAndBlink").maxVl(), 1e-6);
        assertEquals("kick", cfg.punishMode("Movement.Speed"));
    }

    @Test
    void deserializeLegacyReplacesPlaceholders() {
        Component comp = PaperConfig.deserializeLegacy(
                "{prefix}&f{player} &7kicked &8(&e{kicks}&7/{kicks_before_ban}&8)",
                Map.of(
                        "{prefix}", "&8[&bPerfectAC&8]&r ",
                        "{player}", "Steve",
                        "{kicks}", "2",
                        "{kicks_before_ban}", "3"
                )
        );
        String plain = PlainTextComponentSerializer.plainText().serialize(comp);
        assertTrue(plain.contains("[PerfectAC]"));
        assertTrue(plain.contains("Steve"));
        assertTrue(plain.contains("2/3"));
    }

    @Test
    void invalidConfigValuesThrowIllegalArgumentException() throws Exception {
        YamlConfiguration negativeKicks = loadBundledConfig();
        negativeKicks.set("punishments.kicks-before-ban", -1);
        assertThrows(IllegalArgumentException.class, () -> PaperConfig.fromYaml(negativeKicks));

        YamlConfiguration blankFormat = loadBundledConfig();
        blankFormat.set("alerts.format", "   ");
        assertThrows(IllegalArgumentException.class, () -> PaperConfig.fromYaml(blankFormat));

        YamlConfiguration badPunishMode = loadBundledConfig();
        badPunishMode.set("checks.movement.speed.punish", "tempban");
        assertThrows(IllegalArgumentException.class, () -> PaperConfig.fromYaml(badPunishMode));
    }
}
