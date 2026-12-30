# Perfect Anticheat

A modular **Minecraft: Java Edition** anticheat built by **NARO STUDIOS** on **Java 21/25**, **Gradle Kotlin DSL**, **Paper `26.4` API**, and **PacketEvents `2.15.1`**, featuring protocol-aware `ViaVersion`/`ViaBackwards`/`ViaRewind` detection, evidence correlation, server-authoritative KeepAlive/Ping latency compensation, deterministic packet replay, and OpenJDK JMH benchmarking.

## Modules
- `:api` — Transport-agnostic contracts (`Check`, `CheckCategory`, `CheckResult`, `EnvironmentContext`, `PacketFrame`, `PlayerProfileSnapshot`, `ViolationEvent`)
- `:core` — `PacketEngine`, `PlayerStateEngine`, `MovementPredictor`, `CombatAnalyzer`, `LatencyCompensator`, `EvidenceCorrelator`, `ViolationEngine`, `PacketReplayRecorder`, `DebugSnapshot`, `AnticheatConfig`
- `:paper` — Paper `26.4` (`26.4.1.build.94-beta`, `api-version: "26.4"`, Java `25`) plugin (`PerfectAnticheatPlugin`, `PerfectAcCommand`) integrating `PacketEvents` `2.15.1` and optional `ViaVersion` (`5.13.2`), `ViaBackwards` (`5.13.2`), and `ViaRewind` (`EnvironmentContext.clientProtocolVersion`)
- `:benchmarks` — OpenJDK JMH hot-path benchmarks (`PacketEngineBenchmark`)
- `admin-ui/` — Local offline-safe Administration Console (`index.html`)

## Implemented Detection Modules
- **Network & Protocol**: `Network.ProtocolSequence` (NaN/±Infinity guard, out-of-order sequences), `Network.TimingAnomaly` (timer burst indicator)
- **Movement**: `Movement.Fly`, `Movement.Speed` (ice/speed/knockback/TPS-aware), `Movement.NoFallJesus`
- **Combat**: `Combat.ReachAndAura`, `Combat.AutoClicker`
- **Player Actions**: `PlayerAction.ScaffoldAndInventory`

## Build, Test & Benchmark
```bash
gradle check :paper:jar --no-daemon
gradle :benchmarks:runJmh --no-daemon
```

## Documentation
- [Installation Guide](docs/installation.md)
- [Configuration Guide](docs/configuration.md)
- [Administrator Guide](docs/admin-guide.md)
- [Developer Guide](docs/developer-guide.md)
- [Compatibility Matrix](docs/compatibility.md)
- [Licensing Overview](LICENSING.md) & [Third-Party Notices](THIRD_PARTY_NOTICES.md)

## License
- Root `LICENSE` & `:paper` plugin: **GNU GPL-3.0**.
