# Changelog

## [0.1.0-alpha.6] — 2027-01-01
### Added
- **Per-Player Replicated World & Entities (`CompensatedWorld` & `CompensatedEntities`)**:
  - `CompensatedWorld` (`MAX_CHUNKS = 256` LRU, lazy `byte[4096]` 16x16x16 sections across `-64..319`) wired to `CHUNK_DATA`, `UNLOAD_CHUNK`, `BLOCK_CHANGE`, `MULTI_BLOCK_CHANGE`, and `RESPAWN` in `PacketEventsBridge`, with `WorldSample.incomplete()` safety on unloaded chunks.
  - `CompensatedEntities` (`MAX_ENTITIES = 1024`, `20`-snapshot ring buffer) wired to `SPAWN_ENTITY`, `ENTITY_RELATIVE_MOVE`, `ENTITY_TELEPORT`, `DESTROY_ENTITIES`, `SET_PASSENGERS`, and `ENTITY_VELOCITY`, powering RTT+jitter hitbox rewind in `INTERACT_ENTITY`.
- **Predictive Physics & Focused Checks**:
  - Upgraded `MovementPredictor` with `0.03` position-compression uncertainty, knockback grace residual suppression, and expanded liquid swim bounds.
  - Added 3 experimental alert-only checks (`punish: "none"`, `experimental: true` in `config.yml`): `Movement.NoSlow`, `Movement.PhaseAndStep`, and `Movement.Vehicle` (`VEHICLE_MOVE`), bringing total registered checks to **16**.
- **Auditability & Documentation**:
  - Added `PunishmentManager.PunishmentDecision` allow/reject reason tracking (`REJECTED_*` / `ALLOWED_*`).
  - Added `docs/ARCHITECTURE_COMPARISON.md`, `docs/ARCHITECTURE.md`, `docs/DETECTIONS.md`, `docs/PHYSICS.md`, `docs/PROTOCOL.md`, `docs/COMPATIBILITY.md`, `docs/PERFORMANCE.md`, and `docs/FALSE-POSITIVE-POLICY.md`.
### Verification
- Gradle test suite: **47 passed, 0 failed, 0 skipped** (`:core:test` 39 incl. `CompensatedWorldAndEntitiesTest` & expanded `ReplayDatasetTest`, `:paper:test` 8).
- OpenJDK JMH (`:benchmarks:runJmh`): `processLegitMovementPacket` `1044.151 ns/op`, `processLegitCombatAndRotation` `3922.525 ns/op`, `processMultiPlayer100Players` `7189.652 ns/op`.
- Live Paper `26.4-71-9e5b47f` smoke harness (`./scripts/verify-live-paper.sh`, `Checks: 16`, 0 errors). Real Minecraft client gameplay and live Folia multi-region runtime remain **NOT TESTED**.

## [0.1.0-alpha.5] — 2027-01-01
### Fixed
- **Critical `Network.ProtocolSequence` False-Positive Fix**:
  - **Root Cause**: `ProtocolSequenceCheck` previously compared internally generated `sequenceId` counters and local `System.nanoTime()` arrival timestamps across Netty/ViaVersion/modded client frames and bypassed `EvidenceCorrelator`, while `PunishmentManager` did not enforce `punishments.min-correlated-signals`.
  - **Protocol Validation**: Removed synthetic `out_of_order_seq` and `decreasing_timestamp` checks from `ProtocolSequenceCheck`, retaining only genuine malformed protocol validation (`NaN`/`±Infinity` coordinates/rotations, `|pitch| > 90.05f`, invalid attack target distances) routed through `EvidenceCorrelator`.
  - **Alert-Only Default**: Set `checks.network.protocol-sequence` to `punish: "none"`, `setback: false`, `experimental: true` by default and blocked `Network.ProtocolSequence` from triggering automatic kicks or bans.
  - **Enforced Independent-Signal Punishment Gate**: Parsed and enforced `punishments.min-correlated-signals: 2` in `PaperConfig` and `PunishmentManager`, requiring `>= 2` distinct `SignalFamily` observations within a 60s freshness window (with 150ms same-family deduplication) before any automatic kick or ban executes.
### Verification
- Expanded test suite to **42 passed, 0 failed, 0 skipped** (`:core:test` 34 incl. `ReplayDatasetTest`, `:paper:test` 8).
- Verified live Paper `26.4-71-9e5b47f` harness (`./scripts/verify-live-paper.sh`, 0 errors). Real Minecraft client packet-by-packet gameplay and live Folia execution remain **NOT TESTED**.

## [0.1.0-alpha.4] — 2026-12-31
### Added
- **Independent Auto-Kick & 3-Kick Auto-Ban Toggles**:
  - `punishments.auto-kick.enabled` (`true`/`false`) and `punishments.ban-on-kicks.enabled` (`true`/`false`) in `config.yml`.
  - Runtime commands `/perfectac autokick <on|off|status>` and `/perfectac autoban <on|off|status>` (with `perfectanticheat.autokick` / `perfectanticheat.autoban` permissions and persistence to `config.yml`), plus live status in `/perfectac status`.
- **1.21+ / 26.4 Anti-False-Positive Protections**:
  - `PaperEnvironmentSampler`: added protections for `isInsideVehicle()`, `isRiptiding()`, `LEVITATION`, `SLOW_FALLING`, and `DOLPHINS_GRACE`.
  - `CombatCheck`: required `killauraSnapStreak >= 2` for `killaura_snap_yaw` so single legitimate 180° PvP mouse flicks do not false-flag.
### Verification
- Expanded unit test suite to **36 passed, 0 failed, 0 skipped** (`:core:test` 29, `:paper:test` 7).
- Verified live Paper `26.4-71-9e5b47f` smoke test (`Checks: 13`, `autokick` & `autoban` toggles, `reload`, 0 errors/exceptions from PerfectAnticheat).

## [0.1.0-alpha.3] — 2026-12-31
### Fixed
- **P0 Join & Geyser/Bedrock Hotfix**:
  - Isolated `KEEP_ALIVE_ACK` / `PING_ACK` sequence handling so `Network.ProtocolSequence` no longer triggers false-positive join bans.
  - Prevented `(0,0,0)` origin false positives on initial spawn / dimension transitions and separated `USE_ITEM` packet classification.
  - Added a `2.5s` `joinOrTeleportGrace` window across movement/network checks (`FlyCheck`, `SpeedCheck`, `FakeLagAndBlinkCheck`, `TimingAnomalyCheck`).
  - Added Floodgate/Bedrock runtime tolerance in `PaperEnvironmentSampler` and `EnvironmentContext`.
  - Enforced atomic punishment cooldown in `PunishmentManager`.
### Verification
- Expanded unit test suite to **35 passed, 0 failed, 0 skipped** (`:core:test` & `:paper:test`).
- Verified live Paper `26.4-71-9e5b47f` smoke test (`Checks: 13`, 0 errors/exceptions; real Minecraft client packet-by-packet gameplay and live Folia execution remain **NOT TESTED**).

## [0.1.0-alpha.2] — 2026-12-31
### Added
- **13 Registered Checks across 4 Categories**:
  - Combat (6): `Combat.ReachAndAura`, `Combat.AutoClicker`, `Combat.Velocity` (Anti-KB), `Combat.Criticals`, `Combat.AimAndGcd`, `Combat.MaceAndSwap`.
  - Movement (3): `Movement.Fly`, `Movement.Speed`, `Movement.NoFallJesus`.
  - Player Action (1): `PlayerAction.ScaffoldAndInventory` (Scaffold, Tower, FastPlace, FastBreak, InventoryMove, `AutoTotem`, `ChestStealer`).
  - Network (3): `Network.ProtocolSequence`, `Network.TimingAnomaly`, `Network.FakeLagAndBlink`.
- **Verification**:
  - Expanded unit test suite to **30 passed, 0 failed, 0 skipped** (`:core:test` 25, `:paper:test` 5).
  - Verified live Paper `26.4-71-9e5b47f` smoke test (`Checks: 13`) with `packetevents v2.15.1`, `ViaVersion v5.13.2`, and `ViaBackwards v5.13.2`: **PASS** (0 errors/exceptions; real Minecraft client packet-by-packet gameplay and live Folia execution remain **NOT TESTED**).

## [0.1.0-alpha.1] — 2026-12-31
### Added
- **Full Paper `config.yml` (`paper/src/main/resources/config.yml`)**:
  - `terminal-logo.enabled` (72-column NARO STUDIOS ASCII logo on enable) and `chat-protection-banner` (`enabled`, `on-enable`, `on-join`, `delay-ticks`, `message`).
  - `alerts` (`enabled-by-default`, `console-alerts`, `min-confidence`, `format`, `clickable-profile`).
  - `punishments` (`enabled`, `kicks-before-ban: 3`, `reset-kicks-on-ban`, `min-correlated-confidence: 0.70`, `kick-message`, `ban-command`, `ban-reason`, `broadcast-kick`, `broadcast-ban`).
  - Per-check settings (`enabled`, `max-vl`, `setback`, `punish` (`kick`|`ban`|`none`), `experimental`, `vl-decay`) and `protections` (latency compensation, TPS protection, knockback grace, environment margins, ViaVersion support).
- **Expanded `/perfectac` Commands & Permissions**:
  - `reload`, `alerts`, `checks [checkId] [on|off]`, `kicks <player>`, `resetkicks <player>`, `profile <player>`, `status`, `export <player>` with granular `perfectanticheat.*` permissions.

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
