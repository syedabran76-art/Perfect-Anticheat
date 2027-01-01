package com.narostudios.perfectanticheat.paper;

import com.narostudios.perfectanticheat.api.CheckCategory;
import com.narostudios.perfectanticheat.api.EnvironmentContext;
import com.narostudios.perfectanticheat.api.ViolationEvent;
import io.papermc.paper.threadedregions.scheduler.AsyncScheduler;
import io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class PunishmentManagerTest {

    private static final Logger TEST_LOGGER = Logger.getLogger("PunishmentManagerTest");
    private static final List<String> DISPATCHED_COMMANDS = Collections.synchronizedList(new ArrayList<>());
    private static Server serverProxy;

    @TempDir
    Path tempDir;

    @BeforeAll
    static void initBukkitServer() {
        ScheduledTask dummyTask = (ScheduledTask) Proxy.newProxyInstance(
                ScheduledTask.class.getClassLoader(),
                new Class<?>[]{ScheduledTask.class},
                (proxy, method, args) -> {
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return null;
                }
        );

        AsyncScheduler asyncScheduler = (AsyncScheduler) Proxy.newProxyInstance(
                AsyncScheduler.class.getClassLoader(),
                new Class<?>[]{AsyncScheduler.class},
                (proxy, method, args) -> {
                    if ("runNow".equals(method.getName()) && args != null && args.length >= 2 && args[1] instanceof Consumer<?> c) {
                        @SuppressWarnings("unchecked")
                        Consumer<ScheduledTask> taskConsumer = (Consumer<ScheduledTask>) c;
                        taskConsumer.accept(dummyTask);
                        return dummyTask;
                    }
                    return dummyTask;
                }
        );

        GlobalRegionScheduler globalScheduler = (GlobalRegionScheduler) Proxy.newProxyInstance(
                GlobalRegionScheduler.class.getClassLoader(),
                new Class<?>[]{GlobalRegionScheduler.class},
                (proxy, method, args) -> {
                    if ("run".equals(method.getName()) && args != null && args.length >= 2 && args[1] instanceof Consumer<?> c) {
                        @SuppressWarnings("unchecked")
                        Consumer<ScheduledTask> taskConsumer = (Consumer<ScheduledTask>) c;
                        taskConsumer.accept(dummyTask);
                        return dummyTask;
                    }
                    return dummyTask;
                }
        );

        ConsoleCommandSender consoleSender = (ConsoleCommandSender) Proxy.newProxyInstance(
                ConsoleCommandSender.class.getClassLoader(),
                new Class<?>[]{ConsoleCommandSender.class},
                (proxy, method, args) -> null
        );

        serverProxy = (Server) Proxy.newProxyInstance(
                Server.class.getClassLoader(),
                new Class<?>[]{Server.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> "TestPaper";
                    case "getVersion" -> "1.21-test";
                    case "getBukkitVersion" -> "1.21-R0.1-SNAPSHOT";
                    case "getLogger" -> TEST_LOGGER;
                    case "getAsyncScheduler" -> asyncScheduler;
                    case "getGlobalRegionScheduler" -> globalScheduler;
                    case "getConsoleSender" -> consoleSender;
                    case "getOnlinePlayers" -> Collections.emptyList();
                    case "getPlayer" -> null;
                    case "dispatchCommand" -> {
                        if (args != null && args.length >= 2 && args[1] instanceof String cmd) {
                            DISPATCHED_COMMANDS.add(cmd);
                        }
                        yield true;
                    }
                    default -> {
                        Class<?> ret = method.getReturnType();
                        if (ret == boolean.class) yield false;
                        if (ret == int.class) yield 0;
                        if (ret == long.class) yield 0L;
                        if (ret == double.class) yield 0.0;
                        yield null;
                    }
                }
        );

        if (Bukkit.getServer() == null) {
            Bukkit.setServer(serverProxy);
        }
    }

    @BeforeEach
    void clearCommands() {
        DISPATCHED_COMMANDS.clear();
    }

    private Plugin mockPlugin() {
        return (Plugin) Proxy.newProxyInstance(
                Plugin.class.getClassLoader(),
                new Class<?>[]{Plugin.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getDataFolder" -> tempDir.toFile();
                    case "getLogger" -> TEST_LOGGER;
                    case "getServer" -> serverProxy;
                    default -> null;
                }
        );
    }

    private static PaperConfig loadDefaultPaperConfig() throws Exception {
        try (InputStream in = PunishmentManagerTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(in);
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            return PaperConfig.fromYaml(yaml);
        }
    }

    private static ViolationEvent eligibleEvent(UUID playerId, String playerName, String checkName, boolean experimental, double confidence) {
        return new ViolationEvent(
                playerId,
                playerName,
                checkName,
                CheckCategory.MOVEMENT,
                12.0,
                confidence,
                "xz=1.800 limit=0.720",
                Instant.now(),
                12.0,
                true,
                experimental,
                true
        );
    }

    @Test
    void threeKicksEscalatesToBanAndResetsKickCount() throws Exception {
        PaperConfig cfg = loadDefaultPaperConfig();
        assertEquals(3, cfg.kicksBeforeBan());

        UUID playerId = UUID.randomUUID();
        Plugin plugin = mockPlugin();
        EnvironmentContext healthyEnv = EnvironmentContext.NORMAL;

        // Kick 1 (2 independent signal families: MOVEMENT_KINEMATICS + COMBAT_KINEMATICS)
        PunishmentManager pm1 = new PunishmentManager(plugin, cfg);
        pm1.handleViolations(playerId, "Cheater1", List.of(
                eligibleEvent(playerId, "Cheater1", "Movement.Speed", false, 0.92),
                new ViolationEvent(playerId, "Cheater1", "Combat.ReachAndAura", CheckCategory.COMBAT,
                        12.0, 0.92, "reach=4.2", Instant.now(), 12.0, false, false, true)
        ), healthyEnv, 45.0);
        assertEquals(1, pm1.getKicks(playerId));
        assertTrue(DISPATCHED_COMMANDS.isEmpty(), "First violation should kick, not ban");
        pm1.saveSync();

        // Kick 2 (reloaded from punishments.yml)
        PunishmentManager pm2 = new PunishmentManager(plugin, cfg);
        assertEquals(1, pm2.getKicks(playerId), "Kick count must persist in punishments.yml");
        pm2.handleViolations(playerId, "Cheater1", List.of(
                eligibleEvent(playerId, "Cheater1", "Movement.Speed", false, 0.92),
                new ViolationEvent(playerId, "Cheater1", "Combat.ReachAndAura", CheckCategory.COMBAT,
                        12.0, 0.92, "reach=4.2", Instant.now(), 12.0, false, false, true)
        ), healthyEnv, 45.0);
        assertEquals(2, pm2.getKicks(playerId));
        assertTrue(DISPATCHED_COMMANDS.isEmpty(), "Second violation should kick, not ban");
        pm2.saveSync();

        // Kick 3 -> Ban + Reset
        PunishmentManager pm3 = new PunishmentManager(plugin, cfg);
        assertEquals(2, pm3.getKicks(playerId));
        pm3.handleViolations(playerId, "Cheater1", List.of(
                eligibleEvent(playerId, "Cheater1", "Movement.Speed", false, 0.92),
                new ViolationEvent(playerId, "Cheater1", "Combat.ReachAndAura", CheckCategory.COMBAT,
                        12.0, 0.92, "reach=4.2", Instant.now(), 12.0, false, false, true)
        ), healthyEnv, 45.0);
        assertEquals(0, pm3.getKicks(playerId), "reset-kicks-on-ban=true should clear kick record after ban");
        assertEquals(1, DISPATCHED_COMMANDS.size(), "Third kick must escalate to ban command");
        assertTrue(DISPATCHED_COMMANDS.get(0).startsWith("ban Cheater1 "), "Ban command must target Cheater1: " + DISPATCHED_COMMANDS.get(0));
    }

    @Test
    void safetyGatesPreventFalsePunishmentsUnderLagLowConfidenceOrExperimental() throws Exception {
        PaperConfig cfg = loadDefaultPaperConfig();
        UUID playerId = UUID.randomUUID();
        PunishmentManager pm = new PunishmentManager(mockPlugin(), cfg);

        // 1. Experimental check suppressed
        pm.handleViolations(playerId, "Legit1", List.of(eligibleEvent(playerId, "Legit1", "Network.TimingAnomaly", true, 0.95)), EnvironmentContext.NORMAL, 40.0);
        assertEquals(0, pm.getKicks(playerId));

        // 2. Low confidence (< 0.70) suppressed
        pm.handleViolations(playerId, "Legit1", List.of(eligibleEvent(playerId, "Legit1", "Movement.Speed", false, 0.65)), EnvironmentContext.NORMAL, 40.0);
        assertEquals(0, pm.getKicks(playerId));

        // 3. Low TPS (< 18.0) suppressed
        EnvironmentContext lowTpsEnv = new EnvironmentContext(false, false, false, false, false, false, 17.0);
        pm.handleViolations(playerId, "Legit1", List.of(eligibleEvent(playerId, "Legit1", "Movement.Speed", false, 0.95)), lowTpsEnv, 40.0);
        assertEquals(0, pm.getKicks(playerId));

        // 4. High ping (> 450ms) suppressed
        pm.handleViolations(playerId, "Legit1", List.of(eligibleEvent(playerId, "Legit1", "Movement.Speed", false, 0.95)), EnvironmentContext.NORMAL, 480.0);
        assertEquals(0, pm.getKicks(playerId));
        assertTrue(DISPATCHED_COMMANDS.isEmpty());
    }

    @Test
    void joinOrTeleportGraceSuppressesPunishment() throws Exception {
        PaperConfig cfg = loadDefaultPaperConfig();
        UUID playerId = UUID.randomUUID();
        PunishmentManager pm = new PunishmentManager(mockPlugin(), cfg);

        EnvironmentContext graceEnv = new EnvironmentContext(
                false, false, false, false, false, false,
                20.0, EnvironmentContext.LATEST_PROTOCOL_VERSION, true, false
        );

        pm.handleViolations(
                playerId,
                "Joiner1",
                List.of(eligibleEvent(playerId, "Joiner1", "Movement.Speed", false, 0.99)),
                graceEnv,
                25.0
        );
        assertEquals(0, pm.getKicks(playerId), "joinOrTeleportGrace must suppress kick punishment");
        assertTrue(DISPATCHED_COMMANDS.isEmpty(), "joinOrTeleportGrace must suppress ban command dispatch");
    }

    @Test
    void autoKickAndBanOnKicksTogglesControlEscalationIndependently() throws Exception {
        PaperConfig base = loadDefaultPaperConfig().withMinCorrelatedSignals(1);
        Plugin plugin = mockPlugin();

        // 1. autoKickEnabled = false -> no kicks, no bans
        UUID noKickId = UUID.randomUUID();
        PunishmentManager noKickPm = new PunishmentManager(plugin, base.withAutoKickEnabled(false));
        noKickPm.handleViolations(noKickId, "NoKick1", List.of(eligibleEvent(noKickId, "NoKick1", "Movement.Speed", false, 0.95)), EnvironmentContext.NORMAL, 40.0);
        assertEquals(0, noKickPm.getKicks(noKickId), "autoKickEnabled=false must suppress kicks");
        assertTrue(DISPATCHED_COMMANDS.isEmpty());

        // 2. autoKickEnabled = true, banOnKicksEnabled = false -> 3+ kicks without auto-ban
        UUID kickOnlyId = UUID.randomUUID();
        PaperConfig kickOnlyCfg = base.withAutoKickEnabled(true).withBanOnKicksEnabled(false);
        for (int i = 1; i <= 4; i++) {
            PunishmentManager pm = new PunishmentManager(plugin, kickOnlyCfg);
            pm.handleViolations(kickOnlyId, "KickOnly1", List.of(eligibleEvent(kickOnlyId, "KickOnly1", "Movement.Speed", false, 0.95)), EnvironmentContext.NORMAL, 40.0);
            assertEquals(i, pm.getKicks(kickOnlyId), "Kick " + i + " should be recorded without banning");
            assertTrue(DISPATCHED_COMMANDS.isEmpty(), "banOnKicksEnabled=false must never escalate to ban");
            pm.saveSync();
        }
    }

    @Test
    void singleSignalOrProtocolSequenceNeverPunishesWithMinCorrelatedSignalsTwo() throws Exception {
        PaperConfig cfg = loadDefaultPaperConfig();
        assertEquals(2, cfg.minCorrelatedSignals());
        Plugin plugin = mockPlugin();
        UUID playerId = UUID.randomUUID();
        PunishmentManager pm = new PunishmentManager(plugin, cfg);

        // 1. Network.ProtocolSequence must NEVER trigger punishment (even if non-experimental flag were forged)
        ViolationEvent proto = new ViolationEvent(
                playerId, "LegitModded", "Network.ProtocolSequence", CheckCategory.NETWORK,
                10.0, 0.99, "invalid_pitch", Instant.now(), 8.0, false, false, true
        );
        pm.handleViolations(playerId, "LegitModded", List.of(proto), EnvironmentContext.NORMAL, 35.0);
        assertEquals(0, pm.getKicks(playerId), "Network.ProtocolSequence must never auto-kick");
        assertTrue(DISPATCHED_COMMANDS.isEmpty(), "Network.ProtocolSequence must never auto-ban");

        // 2. Single check (Movement.Speed alone) must NOT punish when min-correlated-signals=2
        pm.handleViolations(playerId, "LegitModded", List.of(eligibleEvent(playerId, "LegitModded", "Movement.Speed", false, 0.95)), EnvironmentContext.NORMAL, 35.0);
        assertEquals(0, pm.getKicks(playerId), "Single signal family must not punish under min-correlated-signals=2");

        // 3. Independent second family (Combat.ReachAndAura) corroborating within 60s unlocks kick
        ViolationEvent reach = new ViolationEvent(
                playerId, "LegitModded", "Combat.ReachAndAura", CheckCategory.COMBAT,
                12.5, 0.95, "reach=4.2", Instant.now(), 12.0, false, false, true
        );
        pm.handleViolations(playerId, "LegitModded", List.of(reach), EnvironmentContext.NORMAL, 35.0);
        assertEquals(1, pm.getKicks(playerId), "Two independent signal families must trigger graduated kick");
    }
}
