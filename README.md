<div align="center">

# Perfect Anticheat

**Forensic-Grade Minecraft: Java Edition Anticheat by NARO STUDIOS**

[![CI](https://github.com/syedabran76-art/Perfect-Anticheat/actions/workflows/ci.yml/badge.svg)](https://github.com/syedabran76-art/Perfect-Anticheat/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/syedabran76-art/Perfect-Anticheat?include_prereleases)](https://github.com/syedabran76-art/Perfect-Anticheat/releases)
[![License: GPL-3.0](https://img.shields.io/github/license/syedabran76-art/Perfect-Anticheat)](LICENSE)
![Java 21 / 25](https://img.shields.io/badge/Java-21%20%2F%2025-ED8B00?logo=openjdk&logoColor=white)
![Paper 26.4](https://img.shields.io/badge/Paper-26.4-1E88E5)

Modular packet-level detection, multi-signal evidence correlation, KeepAlive/Ping latency compensation, graduated 3-kicks-to-ban enforcement, deterministic packet replay, and an offline Admin UI — **100% open source (GPL-3.0)**.

[Downloads](#-downloads--requirements) · [Comparison](#-comparison-perfect-anticheat-vs-grimac-vs-vulcan) · [Checks](#-registered-detection-checks-13-checks-across-4-categories) · [Commands](#-configuration--admin-commands) · [Architecture](#-architecture--modules) · [Verification](#-build-test--verification-status)

</div>

---

## Downloads & Requirements

Download the latest build (`PerfectAnticheat-0.1.0-SNAPSHOT.jar`) and verify its integrity with `SHA256SUMS.txt` on **[GitHub Releases](https://github.com/syedabran76-art/Perfect-Anticheat/releases)**.

| Component | Version / Requirement | Status | Notes |
| :--- | :--- | :--- | :--- |
| **Perfect Anticheat** | `PerfectAnticheat-0.1.0-SNAPSHOT.jar` | Artifact | Verify with `SHA256SUMS.txt` from [GitHub Releases](https://github.com/syedabran76-art/Perfect-Anticheat/releases) |
| **Server Platform** | **Paper `26.4`** (Java `21` / `25`) | Required | Built against `api-version: "26.4"`, `folia-supported: true` |
| **PacketEvents** | **`2.15.1`** | **Required** | Netty packet interception dependency |
| **ViaVersion / ViaBackwards** | **`5.13.2`** (and `ViaRewind`) | Optional | Enables protocol-aware client margins (`EnvironmentContext.clientProtocolVersion`) |

See the [Installation Guide](docs/installation.md) for step-by-step setup and checksum verification.

---

## Key Capabilities

- **Multi-Signal Evidence Correlation (`EvidenceCorrelator`):** Combines independent signals (`min-correlated-confidence: 0.70`, `min-correlated-signals: 2`) before escalating to punishments, while staff alerts trigger at `0.55`.
- **Latency & Server-Health Protection:** Server-authoritative KeepAlive/Ping compensation (`max-compensation-ms: 350.0`, `max-punish-ping-ms: 450`), TPS/MSPT gates, and grace windows for knockback, ice, slime, climbables, liquids, and elytra fireworks.
- **Graduated Enforcement:** Built-in **`3 kicks = automatic ban`** (`kicks-before-ban: 3`, persisted in `punishments.yml`) with per-check `enabled`, `max-vl`, `setback`, `punish`, `experimental`, and `vl-decay` controls.
- **Forensic Replay & Offline Admin Console:** Deterministic `PacketReplayRecorder` (`replay-buffer-capacity: 256`), automatic punishment snapshots (`/perfectac export <player>`), and a zero-dependency **`admin-ui/index.html`** snapshot viewer.

---

## Comparison: Perfect Anticheat vs. GrimAC vs. Vulcan

An honest, evidence-backed comparison against **GrimAC** and **Vulcan** (see **[docs/comparison.md](docs/comparison.md)** for the full breakdown, architecture analysis, and maturity gaps):

| Dimension | Perfect Anticheat (`0.1.0-SNAPSHOT`) | GrimAC | Vulcan |
| :--- | :--- | :--- | :--- |
| **License & Cost** | **100% GNU GPL-3.0, ₹0 / Free** (all 13 checks, replay, and offline admin UI included) | **GPL-3.0 open-source base** (free core; paid subscription planned/used for heuristic/ML checks) | **Closed-source, paid commercial plugin** (per-license purchase on SpigotMC/BuiltByBit) |
| **Architecture & Threading** | **4-module Gradle Kotlin DSL** (`:api`, `:core`, `:paper`, `:benchmarks`) + **PacketEvents `2.15.1`** Netty listener + Paper/Folia `EntityScheduler` / `GlobalRegionScheduler` / `AsyncScheduler` | **PacketEvents** Netty packet pipeline + full movement simulation engine; Folia-aware | **Bukkit/Spigot event + PacketEvents** hybrid listener architecture |
| **Detection & Anti-FP Design** | **13 checks across 4 categories** + multi-signal correlation (`min-correlated-confidence: 0.70`, `min-correlated-signals: 2`), KeepAlive/Ping latency compensation, TPS/MSPT gates, ice/slime/climbable/liquid/elytra/knockback grace, ViaVersion margins | **Full client-physics movement prediction** (1:1 simulation) + combat/world checks; extensive real-world false-positive tuning | **Traditional rule/threshold checks** (combat, movement, player) tuned for broad Bukkit/Spigot compatibility |
| **Enforcement & Admin UX** | **Graduated `3 kicks = automatic ban`** (`punishments.yml`), per-check `max-vl`/`setback`/`punish`/`experimental`, 72-col ASCII console logo, chat protection banner, `/perfectac` (`reload`, `alerts`, `checks`, `kicks`, `resetkicks`, `profile`, `status`, `export`), offline `admin-ui/index.html` | Configurable VL/alert/punishment commands via config; standard `/grim` admin commands | Configurable VL/alert/punishment commands + GUI menus via `/vulcan` |
| **Live Production Maturity** | **Early (`0.1.0-SNAPSHOT`)**: 30 unit tests pass, Paper `26.4` smoke test passes (`Checks: 13`); **live client gameplay & live Folia execution NOT TESTED** | **Battle-tested**: years of live 1.8–26.x production soak testing + built-in Geyser/Bedrock exemption | **Battle-tested**: years of commercial Spigot/Paper production deployment |

---

## Registered Detection Checks (13 Checks Across 4 Categories)

| Category | Check ID | Description |
| :--- | :--- | :--- |
| **Combat** | `Combat.ReachAndAura` | Raycast reach & hit-angle / aura detection |
| **Combat** | `Combat.AutoClicker` | Attack cadence & CPS anomaly detection |
| **Combat** | `Combat.Velocity` | Anti-knockback (Anti-KB) vertical/horizontal response verification |
| **Combat** | `Combat.Criticals` | Packet-level critical-hit spoofing detection |
| **Combat** | `Combat.AimAndGcd` | Aimbot / KillAura GCD quantization & snap-rotation analysis |
| **Combat** | `Combat.MaceAndSwap` | Mace smash exploit & rapid attribute/totem swap detection |
| **Movement** | `Movement.Fly` | Air-hover, vertical motion, and gravity-prediction checks |
| **Movement** | `Movement.Speed` | Ice/speed/knockback/TPS-aware horizontal movement validation |
| **Movement** | `Movement.NoFallJesus` | Fall-damage spoofing and liquid-walking checks |
| **Player Action** | `PlayerAction.ScaffoldAndInventory` | Scaffold, Tower, FastPlace, FastBreak, InventoryMove, `AutoTotem`, and `ChestStealer` detection |
| **Network** | `Network.ProtocolSequence` | `NaN`/`±Infinity` guard and out-of-order packet sequence validation |
| **Network** | `Network.TimingAnomaly` | Timer burst and packet-rate anomaly detection |
| **Network** | `Network.FakeLagAndBlink` | FakeLag / Blink packet-withholding & burst-release detection |

---

## Configuration & Admin Commands

### `plugins/PerfectAnticheat/config.yml` Highlights
- **Branding & Banners:** `terminal-logo.enabled` (72-column **NARO STUDIOS** ASCII logo on enable) and `chat-protection-banner` (`on-enable`, `on-join`, `delay-ticks`).
- **Alerts:** `alerts.enabled-by-default`, custom `alerts.format`, and `alerts.console-alerts`.
- **Graduated Punishments:** `kicks-before-ban: 3`, `min-correlated-confidence: 0.70`, enforced `min-correlated-signals: 2` independent signal families before any kick/ban, and independent `auto-kick.enabled` / `ban-on-kicks.enabled` toggles.
- **Per-Check Controls:** Independent `enabled`, `max-vl`, `setback`, `punish`, `experimental`, and `vl-decay` settings for every check (`Network.ProtocolSequence` defaults to alert-only `punish: "none"`, `experimental: true`).
- **Protections:** KeepAlive/Ping latency compensation, TPS/MSPT thresholds, knockback & AABB collision/environment grace ticks, and ViaVersion protocol margins.
- **Offline Admin UI:** Open `admin-ui/index.html` locally in any browser (zero external CDN dependencies) to inspect exported player JSON snapshots without an external backend.

See the [Configuration Guide](docs/configuration.md) for the full schema.

### `/perfectac` Commands
| Command | Description |
| :--- | :--- |
| `/perfectac reload` | Reload `config.yml` and check thresholds |
| `/perfectac alerts` | Toggle live staff violation alerts |
| `/perfectac checks [checkId] [on\|off]` | List registered checks or toggle a check at runtime |
| `/perfectac kicks <player>` | View a player's current graduated kick count |
| `/perfectac resetkicks <player>` | Reset a player's kick counter |
| `/perfectac profile <player>` | Inspect live violation, ping, and correlation state |
| `/perfectac status` | Display plugin, TPS, punishment toggles, and check engine status |
| `/perfectac autokick <on\|off\|status>` | Enable/disable automatic kicking at runtime (persisted to `config.yml`) |
| `/perfectac autoban <on\|off\|status>` | Enable/disable automatic 3-kick ban escalation at runtime (persisted to `config.yml`) |
| `/perfectac export <player>` | Export a forensic JSON snapshot for `admin-ui/index.html` |

See the [Administrator Guide](docs/admin-guide.md) for permissions and workflows.

---

## Architecture & Modules

Built with **Gradle Kotlin DSL** and clean separation between transport contracts, pure-Java detection logic, Paper integration, and benchmarking:

| Module | Purpose |
| :--- | :--- |
| `:api` | Transport-agnostic contracts (`Check`, `CheckCategory`, `CheckConfig`, `CheckResult`, `CollisionContext`, `EnvironmentContext`, `PacketFrame`, `PacketType`, `PlayerProfileSnapshot`, `ViolationEvent`) |
| `:core` | Pure-Java engine (`PacketEngine`, `PlayerStateEngine`, `MovementPredictor`, `CombatAnalyzer`, `LatencyCompensator`, `EvidenceCorrelator`, `ViolationEngine`, `PacketReplayRecorder`, `DebugSnapshot`, `AnticheatConfig`) |
| `:paper` | Paper `26.4` (`api-version: "26.4"`, Java `25`, `folia-supported: true`) plugin (`PerfectAnticheatPlugin`, `PerfectAcCommand`, `PaperConfig`, `AlertManager`, `PunishmentManager`, `PacketEventsBridge`, `PaperEnvironmentSampler`) integrating `PacketEvents` `2.15.1` and optional `ViaVersion` / `ViaBackwards` (`5.13.2`) / `ViaRewind` |
| `:benchmarks` | OpenJDK JMH hot-path benchmarks (`PacketEngineBenchmark`) |
| `admin-ui/` | Local offline-safe Administration Console (`index.html`) |

---

## Build, Test & Verification Status

```bash
gradle check :paper:jar --no-daemon
gradle :benchmarks:runJmh --no-daemon
./scripts/verify-live-paper.sh
```

| Verification Area | Status | Details |
| :--- | :--- | :--- |
| **Unit & Replay Tests** | **PASS (42 / 42)** | `42 passed, 0 failed, 0 skipped` (`:core:test` 34 incl. `ReplayDatasetTest`, `:paper:test` 8) |
| **JMH Benchmarks** | **PASS** | `830.7 ns/op` movement, `1703.8 ns/op` combat+look pair, `2930.7 ns/op` 100-player load (OpenJDK 21, JMH 1.37) |
| **Server Smoke Test** | **PASS** | Repeatable `./scripts/verify-live-paper.sh` on `Paper 26.4-71-9e5b47f` (`Checks: 13`) with `packetevents v2.15.1`, `ViaVersion v5.13.2`, `ViaBackwards v5.13.2` (0 errors) |
| **Live Client Gameplay** | **NOT TESTED** | Real Minecraft client packet-by-packet gameplay & hacked-client false-positive soak testing have not yet been executed |
| **Live Folia Execution** | **NOT TESTED** | `folia-supported: true` and Folia schedulers are implemented, but live multi-region Folia server execution has not yet been tested |

---

## Documentation & License

- [Installation Guide](docs/installation.md)
- [Configuration Guide](docs/configuration.md)
- [Administrator Guide](docs/admin-guide.md)
- [Developer Guide](docs/developer-guide.md)
- [Competitive Comparison (GrimAC & Vulcan)](docs/comparison.md)
- [Licensing Overview](LICENSING.md) & [Third-Party Notices](THIRD_PARTY_NOTICES.md)

Licensed under **GNU GPL-3.0** (`LICENSE` & `:paper` plugin).
