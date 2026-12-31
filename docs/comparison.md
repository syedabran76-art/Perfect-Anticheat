# Competitive Comparison: Perfect Anticheat vs. GrimAC vs. Vulcan

An honest, evidence-backed comparison of **Perfect Anticheat** against **GrimAC** and **Vulcan** across licensing, architecture, detection design, enforcement/admin UX, and current maturity.

> **Verification Transparency:** Every Perfect Anticheat claim in this document is verified against the repository's implemented codebase (`README.md`, `paper/src/main/resources/config.yml`, `paper/src/main/resources/paper-plugin.yml`, and `:api` / `:core` / `:paper` / `:benchmarks` sources). Live Minecraft client packet-by-packet gameplay and live Folia server execution for Perfect Anticheat are currently **NOT TESTED** and are explicitly marked as such below.

---

## At-a-Glance Summary

| Dimension | Perfect Anticheat (`0.1.0-SNAPSHOT`) | GrimAC | Vulcan |
| :--- | :--- | :--- | :--- |
| **License & Cost** | **100% GNU GPL-3.0, ₹0 / Free** (all 13 checks, replay, and offline admin UI included) | **GPL-3.0 open-source base** (free core; paid subscription planned/used for heuristic/ML checks) | **Closed-source, paid commercial plugin** (per-license purchase on SpigotMC/BuiltByBit) |
| **Architecture & Threading** | **4-module Gradle Kotlin DSL** (`:api`, `:core`, `:paper`, `:benchmarks`) + **PacketEvents `2.15.1`** Netty listener + Paper/Folia `EntityScheduler` / `GlobalRegionScheduler` / `AsyncScheduler` | **PacketEvents** Netty packet pipeline + full movement simulation engine; Folia-aware | **Bukkit/Spigot event + PacketEvents** hybrid listener architecture |
| **Detection & Anti-FP Design** | **13 checks across 4 categories** + multi-signal correlation (`min-correlated-confidence: 0.70`, `min-correlated-signals: 2`), KeepAlive/Ping latency compensation, TPS/MSPT gates, ice/slime/climbable/liquid/elytra/knockback grace, ViaVersion margins | **Full client-physics movement prediction** (1:1 simulation) + combat/world checks; extensive real-world false-positive tuning | **Traditional rule/threshold checks** (combat, movement, player) tuned for broad Bukkit/Spigot compatibility |
| **Enforcement & Admin UX** | **Graduated `3 kicks = automatic ban`** (`punishments.yml`), per-check `max-vl`/`setback`/`punish`/`experimental`, 72-col ASCII console logo, chat protection banner, `/perfectac` (`reload`, `alerts`, `checks`, `kicks`, `resetkicks`, `profile`, `status`, `export`), offline `admin-ui/index.html` | Configurable VL/alert/punishment commands via config; standard `/grim` admin commands | Configurable VL/alert/punishment commands + GUI menus via `/vulcan` |
| **Live Production Maturity** | **Early (`0.1.0-SNAPSHOT`)**: 30 unit tests pass, Paper `26.4` smoke test passes (`Checks: 13`); **live client gameplay & live Folia execution NOT TESTED** | **Battle-tested**: years of live 1.8–26.x production soak testing + built-in Geyser/Bedrock exemption | **Battle-tested**: years of commercial Spigot/Paper production deployment |

---

## 1. Licensing & Cost

| Aspect | Perfect Anticheat | GrimAC | Vulcan |
| :--- | :--- | :--- | :--- |
| **Source Availability** | Fully open source (`LICENSE`, `LICENSING.md`) | Open-source core (`GrimAnticheat/Grim`) | Closed-source proprietary JAR |
| **License** | **GNU GPL-3.0** across root & `:paper` plugin | **GNU GPL-3.0** for open-source base | Commercial EULA (paid license) |
| **Price** | **₹0 / Free** — no paid tiers, no paywalled checks | Free core; **paid subscription** planned/used for advanced heuristic checks | **Paid** upfront purchase |
| **Self-Hosting & Inspection** | Full source inspection, local builds (`gradle check :paper:jar`), JMH benchmarks (`:benchmarks`), and offline `admin-ui/index.html` at zero cost | Full source inspection for core; heuristic/paid tier governed separately | Cannot inspect or audit source code |

**Takeaway:** Perfect Anticheat commits to **100% GPL-3.0 with ₹0 cost** and no split between free and paid check tiers. GrimAC offers a strong GPL-3.0 core with paid heuristic extensions, while Vulcan is a traditional closed-source commercial plugin.

---

## 2. Architecture & Threading

### Perfect Anticheat
- **Clean Multi-Module Separation:**
  - `:api` — Transport-agnostic contracts (`Check`, `CheckCategory`, `CheckConfig`, `CheckResult`, `EnvironmentContext`, `PacketFrame`, `PacketType`, `PlayerProfileSnapshot`, `ViolationEvent`).
  - `:core` — Pure Java engine (`PacketEngine`, `PlayerStateEngine`, `MovementPredictor`, `CombatAnalyzer`, `LatencyCompensator`, `EvidenceCorrelator`, `ViolationEngine`, `PacketReplayRecorder`, `DebugSnapshot`, `AnticheatConfig`).
  - `:paper` — Paper `26.4` (`api-version: "26.4"`, Java `21`/`25`, `folia-supported: true`) adapter (`PerfectAnticheatPlugin`, `PerfectAcCommand`, `PaperConfig`, `AlertManager`, `PunishmentManager`, `PacketEventsBridge`, `PaperEnvironmentSampler`).
  - `:benchmarks` — OpenJDK JMH hot-path benchmarks (`PacketEngineBenchmark`).
- **Threading Model (Code-Verified):**
  - **Netty I/O Threads:** `PacketEventsBridge` extends `PacketListenerAbstract` (`PacketListenerPriority.NORMAL`), decoding incoming/outgoing packets without blocking the main server tick.
  - **Folia / Paper Region Threads:** `PaperEnvironmentSampler` schedules `player.getScheduler().runAtFixedRate(...)` (`EntityScheduler`) so world/block/entity state is sampled strictly on each player's owning region thread.
  - **Punishment & I/O Dispatch:** `PunishmentManager` executes setbacks and kicks via `player.getScheduler().run(...)`, ban commands via `Bukkit.getGlobalRegionScheduler().run(...)`, and `punishments.yml` / snapshot persistence via `getAsyncScheduler().runNow(...)`. `AlertManager` dispatches staff alerts asynchronously via `getAsyncScheduler().runNow(...)`.

### GrimAC
- Uses **PacketEvents** on Netty threads paired with a **per-player full-physics movement simulation** that mirrors Minecraft client movement math tick-by-tick, with Folia region-thread support.
- Deeply coupled to exact Minecraft version physics tables and block/entity collision shapes.

### Vulcan
- Uses a **Bukkit/Spigot event + PacketEvents** hybrid model designed for broad compatibility across Spigot, Paper, and forks.
- Traditional tick/event-driven check pipeline rather than a transport-agnostic `:api`/`:core`/`:paper` split.

---

## 3. Detection & Anti-False-Positive Design

### Perfect Anticheat
- **13 Registered Checks Across 4 Categories** (from `config.yml` & `README.md`):
  - **Combat (6):**
    - `Combat.ReachAndAura` — Raycast reach (`max-reach-blocks: 3.15`) & hit-angle / aura detection
    - `Combat.AutoClicker` — Attack cadence & CPS anomaly detection (`max-cps: 20`)
    - `Combat.Velocity` — Anti-knockback vertical/horizontal response verification
    - `Combat.Criticals` — Packet-level critical-hit spoofing detection
    - `Combat.AimAndGcd` — Aimbot / KillAura GCD quantization & snap-rotation analysis
    - `Combat.MaceAndSwap` — Mace smash exploit & rapid attribute/totem swap detection
  - **Movement (3):**
    - `Movement.Fly` — Air-hover, vertical motion, and gravity-prediction checks
    - `Movement.Speed` — Ice/speed/knockback/TPS-aware horizontal movement validation (`max-horizontal-speed-per-tick: 0.72`)
    - `Movement.NoFallJesus` — Fall-damage spoofing and liquid-walking checks
  - **Player Action (1, `experimental: true`):**
    - `PlayerAction.ScaffoldAndInventory` — Scaffold, Tower, FastPlace, FastBreak, InventoryMove, `AutoTotem`, and `ChestStealer` detection
  - **Network (3):**
    - `Network.ProtocolSequence` — `NaN`/`±Infinity` guard and out-of-order packet sequence validation
    - `Network.TimingAnomaly` (`experimental: true`) — Timer burst and packet-rate anomaly detection
    - `Network.FakeLagAndBlink` — FakeLag / Blink packet-withholding & burst-release detection
- **Multi-Signal Evidence Correlation (`EvidenceCorrelator`):**
  - Requires `min-correlated-confidence: 0.70` and `min-correlated-signals: 2` before escalating to punishments, while alerts trigger at `alerts.min-confidence: 0.55`.
  - Experimental checks (`allow-experimental-punish: false` by default) cannot trigger kicks/bans unless explicitly enabled by an admin.
- **Anti-False-Positive Protections (`protections` in `config.yml`):**
  - **Latency Compensation:** KeepAlive/Ping tracking up to `max-compensation-ms: 350.0`, `max-punish-ping-ms: 450`, and `jitter-buffer-multiplier: 1.25`.
  - **TPS / MSPT Protection:** Suspends checks below `min-tps-for-checks: 16.5`; suspends punishments below `min-tps-for-punish: 18.0` or above `max-mspt-for-punish: 60.0`.
  - **Knockback & Environment Grace:** `knockback-grace.ticks: 12` (with `velocity-packet-buffer: true`), `ice-grace-ticks: 15`, `slime-grace-ticks: 15`, `climbable-grace-ticks: 8`, `liquid-exit-grace-ticks: 10`, `elytra-firework-grace-ticks: 20`.
  - **ViaVersion / ViaBackwards / ViaRewind Awareness:** Protocol-specific margins (`legacy-1-8-hitbox-margin: 0.10`, `legacy-1-8-movement-margin: 0.03`, `modern-movement-margin: 0.005`) via `EnvironmentContext.clientProtocolVersion`.

### GrimAC
- **Strength:** Full 1:1 client movement prediction simulates nearly every vanilla movement mechanic (boats, pistons, shulkers, elytra, trident, water/bubble columns, slime/honey, entity cramming) with minimal reliance on static speed caps.
- **Trade-off:** Higher simulation complexity and tighter coupling to exact Minecraft version quirks.

### Vulcan
- **Strength:** Broad set of modular combat, movement, and player checks with years of community-tuned thresholds and presets for survival, minigames, and practice servers.
- **Trade-off:** Threshold/heuristic checks can require more manual tuning for edge-case mechanics compared to full prediction engines.

---

## 4. Enforcement & Admin UX

| Feature | Perfect Anticheat | GrimAC | Vulcan |
| :--- | :--- | :--- | :--- |
| **Graduated Punishment** | Built-in **3 kicks = automatic ban** (`kicks-before-ban: 3`, persisted in `punishments.yml`, `reset-kicks-on-ban: true`), configurable kick screen & kick/ban broadcasts | Configurable command execution per check/VL threshold | Configurable command execution per check/VL threshold |
| **Per-Check Controls** | `enabled`, `max-vl`, `setback`, `punish`, `experimental`, `vl-decay` per check in `config.yml` | Per-check config files (`punishments.yml`, `checks.yml`) | Per-check config + in-game GUI |
| **Console & Chat Branding** | **72-column NARO STUDIOS ASCII terminal logo** (`terminal-logo.enabled`) + configurable **`chat-protection-banner`** (`on-enable`, `on-join`, `delay-ticks: 20`) | Standard console startup logs; configurable alert format | Standard console startup logs; configurable alert format |
| **Admin Commands** | `/perfectac` suite: `reload`, `alerts`, `checks [checkId] [on\|off]`, `kicks <player>`, `resetkicks <player>`, `profile <player>`, `status`, `export <player>` | `/grim` suite (`alerts`, `profile`, `help`, `perf`, `reload`, `spectate`, `verbose`, etc.) | `/vulcan` suite (`alerts`, `verbose`, `profile`, `logs`, `reload`, GUI, etc.) |
| **Diagnostics & Replay** | `PacketReplayRecorder` (`replay-buffer-capacity: 256`), `auto-snapshot-on-punish: true`, `/perfectac export <player>` JSON snapshots | Packet/movement debug logs & verbose mode | Log files & violation history lookup |
| **Offline Admin UI** | Self-contained, offline-safe **`admin-ui/index.html`** snapshot viewer (₹0, no external backend required) | None built-in (community/external web panels) | None built-in (in-game GUI + external addons) |

---

## 5. Honest Maturity & Gaps

To help server owners make an informed decision, here is an unfiltered assessment of where **Perfect Anticheat** stands today versus **GrimAC** and **Vulcan**:

1. **Live Client Gameplay Verification (Gap):**
   - Perfect Anticheat passes **30 unit tests** (`:core:test` 25, `:paper:test` 5) and a **Paper `26.4-71-9e5b47f` server smoke test** (`Checks: 13`, with `PacketEvents 2.15.1`, `ViaVersion 5.13.2`, `ViaBackwards 5.13.2`, 0 errors/exceptions).
   - However, **live Minecraft client packet-by-packet gameplay testing** (real players joining, PvPing, triggering edge-case blocks/vehicles/enchantments, and validating false-positive rates against real hacked clients) is currently **`NOT TESTED`**.
   - By contrast, **GrimAC** and **Vulcan** have years of battle-tested production soak testing across thousands of live servers.
2. **Live Folia Execution (Gap):**
   - Perfect Anticheat declares `folia-supported: true` in `paper-plugin.yml` and implements Folia `EntityScheduler`, `GlobalRegionScheduler`, and `AsyncScheduler` calls in `:paper`.
   - However, **live Folia multi-region server execution is currently `NOT TESTED`**.
3. **Simulation Depth vs. GrimAC:**
   - GrimAC's 1:1 movement prediction engine covers a much deeper catalog of legacy and modern edge cases (e.g., complex vehicle/piston/block-interaction chains across 1.8–26.x) than Perfect Anticheat's current `MovementPredictor` + grace-tick model.
4. **Geyser / Bedrock Exemption:**
   - GrimAC includes established **Geyser/Bedrock player exemption** handling out of the box.
   - Perfect Anticheat targets **Minecraft: Java Edition** (`README.md`) and does **not** currently implement built-in Geyser/Bedrock exemption.

---

## Summary Recommendation

- Choose **GrimAC** today if you need a **battle-tested, production-proven** 1.8–26.x movement prediction anticheat with Geyser/Bedrock exemption on a live public network right now.
- Choose **Vulcan** today if you want a **commercial, out-of-the-box** Spigot/Paper anticheat with years of preset tuning and in-game GUI management.
- Choose **Perfect Anticheat** if you want a **clean-room, 100% GPL-3.0 (₹0)** modular Java 21/25 + Paper `26.4` + PacketEvents `2.15.1` codebase with built-in multi-signal correlation, `3 kicks = automatic ban`, `/perfectac` diagnostics, and an offline `admin-ui/index.html` viewer—and you are evaluating, contributing to, or testing an early-stage (`0.1.0-SNAPSHOT`) architecture ahead of live client & Folia soak testing.
