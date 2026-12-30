# Developer & Compatibility Guide

## Architecture
- `:api`, `:core`, and `:benchmarks` target **Java 21** with zero Bukkit/Paper/PacketEvents dependencies.
- `:paper` targets **Java 25** (`Paper 26.4`, `26.4.1.build.94-beta`, `api-version: "26.4"`), adapts `PacketEvents` (`2.15.1`) into `PacketFrame` events, and supplies `EnvironmentContext` (TPS + `clientProtocolVersion` when `ViaVersion`/`ViaBackwards`/`ViaRewind` are present).
- `:benchmarks` runs OpenJDK JMH microbenchmarks (`gradle :benchmarks:runJmh`).

## Compatibility Status
| Platform / Target | Status | Notes |
| :--- | :--- | :--- |
| Java 21 (`:api`, `:core`, `:benchmarks`) & Java 25 (`:paper`) | **PASS** | Compiled with `-Xlint:all,-serial` (`gradle check :paper:jar --no-daemon --console=plain`) |
| `:core` Unit, Concurrency & `jqwik` Suite | **PASS** | **16 / 16** tests passed in `PacketEngineTest` (`0` failed, `0` skipped, including `legacy18ViaVersionClientDoesNotFalseFlagCombatOrTiming`, `pre121ViaBackwardsClientTranslationGracePreventsSpeedFalsePositives`, and `jqwik` 1,000-try property test) |
| Paper `26.4` Live Server (`build 71` + `PacketEvents 2.15.1` + `ViaVersion 5.13.2` + `ViaBackwards 5.13.2`) | **PASS (Lifecycle & Commands)** / **NOT TESTED (Real Client)** | Verified `ViaVersion=true, ViaBackwards=true`, `/perfectac status` & `alerts`, and clean shutdown with `0` errors |
| Folia Live Server | **NOT TESTED** | `folia-supported: true`, `AsyncScheduler`, per-player synchronization, and Folia `getTPS()` guard; requires live Folia verification |
| Real Minecraft Client Network Gameplay (`1.8`–`26.4`) | **NOT TESTED** | Requires live client connection & packet capture corpus |

## Verified Performance & Fixed Defects
- **JMH (`PacketEngineBenchmark.processLegitMovementPacket`)**: **`363.555 ± 209.172 ns/op`** (`min 353.676`, `max 376.127`, `stdev 11.465 ns/op`) on OpenJDK `21.0.13.0.3`, 4 vCPUs Xeon `2.30GHz`, 15 GiB RAM.
- **Release Candidate JAR SHA-256**: `e1e3857eb095c6c62fdba8f7faa8df750b5b3ebada631086f3911a64b8b78aa2` (`paper/build/libs/PerfectAnticheat-0.1.0-SNAPSHOT.jar`).
- **Fixed Defects**: Paper `BasicCommand` + `LifecycleEvents.COMMANDS` startup crash, `Check.removePlayer(UUID)` disconnect cleanup, post-quit `UserDisconnectEvent` eviction, Folia `getTPS()` guard, and `player.getEyeHeight()` sampling.
