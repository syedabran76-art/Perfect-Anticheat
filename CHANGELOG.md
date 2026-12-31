# Changelog

## [Unreleased]
### Added
- **10 Registered Checks across 4 Categories**:
  - Combat: `Combat.ReachAndAura`, `Combat.AutoClicker`, `Combat.Velocity` (Anti-KB), `Combat.Criticals`.
  - Movement: `Movement.Fly`, `Movement.Speed`, `Movement.NoFallJesus`.
  - Player Action: `PlayerAction.ScaffoldAndInventory` (Scaffold, Tower, FastPlace, FastBreak, InventoryMove).
  - Network: `Network.ProtocolSequence`, `Network.TimingAnomaly`.
- **Full Paper `config.yml` (`paper/src/main/resources/config.yml`)**:
  - `terminal-logo.enabled` (72-column NARO STUDIOS ASCII logo on enable) and `chat-protection-banner` (`enabled`, `on-enable`, `on-join`, `delay-ticks`, `message`).
  - `alerts` (`enabled-by-default`, `console-alerts`, `min-confidence`, `format`, `clickable-profile`).
  - `punishments` (`enabled`, `kicks-before-ban: 3`, `reset-kicks-on-ban`, `min-correlated-confidence: 0.70`, `kick-message`, `ban-command`, `ban-reason`, `broadcast-kick`, `broadcast-ban`).
  - Per-check settings (`enabled`, `max-vl`, `setback`, `punish` (`kick`|`ban`|`none`), `experimental`, `vl-decay`) and `protections` (latency compensation, TPS protection, knockback grace, environment margins, ViaVersion support).
- **Expanded `/perfectac` Commands & Permissions**:
  - `reload`, `alerts`, `checks [checkId] [on|off]`, `kicks <player>`, `resetkicks <player>`, `profile <player>`, `status`, `export <player>` with granular `perfectanticheat.*` permissions.
- **Verification**:
  - Expanded unit test suite to **27 passed, 0 failed, 0 skipped** (`:core:test` 22, `:paper:test` 5).
  - Verified live Paper `26.4-71-9e5b47f` smoke test with `packetevents v2.15.1`, `ViaVersion v5.13.2`, and `ViaBackwards v5.13.2`: **PASS** (0 errors/exceptions; real Minecraft client packet-by-packet gameplay remains **NOT TESTED**).

## [0.1.0-SNAPSHOT] — 2026-12-30
### Added
- Multi-module Java 21 + Gradle Kotlin DSL build (`:api`, `:core`, `:paper`, `:benchmarks`) with `-Xlint:all,-serial`.
- `EnvironmentContext`, `EvidenceCorrelator`, `TimingAnomalyCheck`, `AutoClickerCheck`, `DebugSnapshot` JSON exporter, and `AnticheatConfig.fromProperties`.
- `/perfectac` admin command (`status`, `alerts`, `profile`, `check`, `export`) with `perfectanticheat.admin` permission.
- Functional `admin-ui/index.html` with snapshot JSON import, packet replay scrubber, and `config.properties` generator.
- Full JUnit 5 + `jqwik` test suite, OpenJDK JMH `runJmh` task, SHA-pinned GitHub Actions CI, and `docs/` guides.

### Fixed
- Short-circuited `NaN`/`±Infinity` frames in `PacketEngine` before `lastMovementFrame` updates.
- Enforced server-issued KeepAlive/Ping nonce correlation in `PlayerStateEngine`.
- Added atomic `ViolationEngine` updates, `remove(UUID)` disconnect cleanup, and full `PacketEvents` wrapper decoding in `PerfectAnticheatPlugin`.
