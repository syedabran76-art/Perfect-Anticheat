# Perfect Anticheat

A modular **Minecraft: Java Edition** anticheat built by **NARO STUDIOS** on **Java 21**, **Gradle Kotlin DSL**, **Paper API**, and **PacketEvents**, with Folia-ready state isolation, latency compensation, deterministic packet replay, and OpenJDK JMH benchmarking.

## Modules
- `:api` — Transport-agnostic contracts (`Check`, `CheckCategory`, `CheckResult`, `PacketFrame`, `ViolationEvent`)
- `:core` — `PacketEngine`, `PlayerStateEngine`, `MovementPredictor`, `CombatAnalyzer`, `LatencyCompensator`, `ViolationEngine`, `PacketReplayRecorder`, `AnticheatConfig`
- `:paper` — Paper `1.21` / Folia-ready plugin (`PerfectAnticheatPlugin`) integrating `PacketEvents`
- `:benchmarks` — OpenJDK JMH hot-path benchmarks (`PacketEngineBenchmark`)
- `admin-ui/` — Local Administration Interface (`index.html`)

## Build & Test
```bash
gradle check
```

## Governance & License
- Developed under NARO STUDIOS' ₹0 Zero-Budget Policy.
- Public repository publication and releases require explicit Founder approval.
