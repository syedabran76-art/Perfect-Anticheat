# Perfect Anticheat

A modular **Minecraft: Java Edition** anticheat built by **NARO STUDIOS** on **Java 21/25**, **Gradle Kotlin DSL**, **Paper `26.4` API**, and **PacketEvents `2.15.1`**, featuring protocol-aware `ViaVersion`/`ViaBackwards`/`ViaRewind` detection, evidence correlation, server-authoritative KeepAlive/Ping latency compensation, graduated kick-before-ban punishments, deterministic packet replay, and OpenJDK JMH benchmarking.

## Modules
- `:api` — Transport-agnostic contracts (`Check`, `CheckCategory`, `CheckConfig`, `CheckResult`, `EnvironmentContext`, `PacketFrame`, `PacketType`, `PlayerProfileSnapshot`, `ViolationEvent`)
- `:core` — `PacketEngine`, `PlayerStateEngine`, `MovementPredictor`, `CombatAnalyzer`, `LatencyCompensator`, `EvidenceCorrelator`, `ViolationEngine`, `PacketReplayRecorder`, `DebugSnapshot`, `AnticheatConfig`
- `:paper` — Paper `26.4` (`api-version: "26.4"`, Java `25`, `folia-supported: true`) plugin (`PerfectAnticheatPlugin`, `PerfectAcCommand`, `PaperConfig`, `AlertManager`, `PunishmentManager`, `PacketEventsBridge`) integrating `PacketEvents` `2.15.1` and optional `ViaVersion` (`5.13.2`), `ViaBackwards` (`5.13.2`), and `ViaRewind` (`EnvironmentContext.clientProtocolVersion`)
- `:benchmarks` — OpenJDK JMH hot-path benchmarks (`PacketEngineBenchmark`)
- `admin-ui/` — Local offline-safe Administration Console (`index.html`)

## Registered Detection Checks (10 Checks Across 4 Categories)
- **Combat**:
  - `Combat.ReachAndAura` — Raycast reach & hit-angle / aura detection
  - `Combat.AutoClicker` — Attack cadence & CPS anomaly detection
  - `Combat.Velocity` — Anti-knockback (Anti-KB) vertical/horizontal response verification
  - `Combat.Criticals` — Packet-level critical-hit spoofing detection
- **Movement**:
  - `Movement.Fly` — Air-hover, vertical motion, and gravity-prediction checks
  - `Movement.Speed` — Ice/speed/knockback/TPS-aware horizontal movement validation
  - `Movement.NoFallJesus` — Fall-damage spoofing and liquid-walking checks
- **Player Action**:
  - `PlayerAction.ScaffoldAndInventory` — Scaffold, Tower, FastPlace, FastBreak, and InventoryMove detection
- **Network**:
  - `Network.ProtocolSequence` — `NaN`/`±Infinity` guard and out-of-order packet sequence validation
  - `Network.TimingAnomaly` — Timer burst and packet-rate anomaly detection

## Paper Configuration & Admin Commands
- **Configuration (`plugins/PerfectAnticheat/config.yml`)**: Includes `terminal-logo.enabled` (72-column NARO STUDIOS ASCII logo on enable), `chat-protection-banner`, `alerts` (`enabled-by-default`, `format`, `console-alerts`), `punishments` (`kicks-before-ban: 3`, `min-correlated-confidence: 0.70`, kick/ban messages & broadcasts), per-check tuning (`enabled`, `max-vl`, `setback`, `punish`, `experimental`, `vl-decay`), and `protections` (latency compensation, TPS protection, knockback grace, environment margins, ViaVersion support). See [Configuration Guide](docs/configuration.md).
- **Commands (`/perfectac`)**: `reload`, `alerts`, `checks [checkId] [on|off]`, `kicks <player>`, `resetkicks <player>`, `profile <player>`, `status`, `export <player>`. See [Administrator Guide](docs/admin-guide.md).

## Build, Test & Verification Status
```bash
gradle check :paper:jar --no-daemon
gradle :benchmarks:runJmh --no-daemon
```
- **Unit Tests**: **27 passed, 0 failed, 0 skipped** (`:core:test` 22, `:paper:test` 5).
- **Live Server Smoke Test**: **PASS** on `Paper 26.4-71-9e5b47f` with `packetevents v2.15.1`, `ViaVersion v5.13.2`, and `ViaBackwards v5.13.2` (0 errors/exceptions).
- **Scope Note**: Real Minecraft client packet-by-packet gameplay remains **NOT TESTED**.

## Documentation
- [Installation Guide](docs/installation.md)
- [Configuration Guide](docs/configuration.md)
- [Administrator Guide](docs/admin-guide.md)
- [Developer Guide](docs/developer-guide.md)
- [Licensing Overview](LICENSING.md) & [Third-Party Notices](THIRD_PARTY_NOTICES.md)

## License
- Root `LICENSE` & `:paper` plugin: **GNU GPL-3.0**.
