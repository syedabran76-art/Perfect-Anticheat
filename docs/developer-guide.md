# Developer & Compatibility Guide

## Architecture
- `:api` and `:core` are pure Java 21 with zero Bukkit/Paper/PacketEvents dependencies.
- `:paper` adapts `PacketEvents` (`2.7.0`) into `PacketFrame` events and supplies `EnvironmentContext` (TPS).
- `:benchmarks` runs OpenJDK JMH microbenchmarks (`gradle :benchmarks:runJmh`).

## Compatibility Status
| Platform / Target | Status | Notes |
| :--- | :--- | :--- |
| Java 21 (OpenJDK `21.0.13.0.3`) | **PASS** | Compiled with `-Xlint:all,-serial` (`gradle check :paper:jar --no-daemon --console=plain`) |
| `:core` Unit, Concurrency & `jqwik` Suite | **PASS** | **14 / 14** tests passed in `PacketEngineTest` (`0` failed, `0` skipped, including `jqwik` 1,000-try property test) |
| Paper `1.21.4` Live Server (`build 232` + `PacketEvents 2.7.0`) | **PASS (Lifecycle & Commands)** / **NOT TESTED (Real Client)** | Verified plugin enable (`Perfect Anticheat enabled (Java 21 / Paper 1.21)`), `/perfectac status`, `/perfectac alerts`, `/perfectac check Movement.Speed off/on`, and clean `Disabling PerfectAnticheat` shutdown with zero errors/exceptions |
| Folia Live Server | **NOT TESTED** | `folia-supported: true`, `AsyncScheduler`, per-player synchronization, and Folia `getTPS()` guard; requires live Folia verification |
| Multi-Version Clients (`ViaVersion`) | **NOT TESTED** | Requires live multi-client test matrix |

## Verified Performance & Fixed Defects
- **JMH (`PacketEngineBenchmark.processLegitMovementPacket`)**: **`363.555 ± 209.172 ns/op`** (`min 353.676`, `max 376.127`, `stdev 11.465 ns/op`) on OpenJDK `21.0.13.0.3`, 4 vCPUs Xeon `2.30GHz`, 15 GiB RAM.
- **Release Candidate JAR SHA-256**: `e1e3857eb095c6c62fdba8f7faa8df750b5b3ebada631086f3911a64b8b78aa2` (`paper/build/libs/PerfectAnticheat-0.1.0-SNAPSHOT.jar`).
- **Fixed Defects**: Paper `BasicCommand` + `LifecycleEvents.COMMANDS` startup crash, `Check.removePlayer(UUID)` disconnect cleanup, post-quit `UserDisconnectEvent` eviction, Folia `getTPS()` guard, and `player.getEyeHeight()` sampling.
