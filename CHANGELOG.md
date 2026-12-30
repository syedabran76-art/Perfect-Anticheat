# Changelog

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
