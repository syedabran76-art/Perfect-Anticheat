# Changelog

## [0.1.0-SNAPSHOT] — 2026-12-30
### Added
- Multi-module Java 21 + Gradle Kotlin DSL build (`:api`, `:core`, `:paper`, `:benchmarks`).
- Core engines: `PacketEngine`, `PlayerStateEngine`, `MovementPredictor`, `CombatAnalyzer`, `LatencyCompensator`, `ViolationEngine`, `PacketReplayRecorder`, `AnticheatConfig`.
- Detection checks across `NETWORK`, `MOVEMENT`, `COMBAT`, and `PLAYER_ACTION`.
- Paper `1.21` / Folia-ready `PerfectAnticheatPlugin` with `PacketEvents` listener.
- JUnit 5 + `jqwik` property-based tests and OpenJDK JMH benchmark suite.
- Local Administration Interface (`admin-ui/index.html`).
