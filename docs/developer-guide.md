# Developer & Compatibility Guide

## Architecture
- `:api` and `:core` are pure Java 21 with zero Bukkit/Paper/PacketEvents dependencies.
- `:paper` adapts `PacketEvents` (`2.7.0`) into `PacketFrame` events and supplies `EnvironmentContext` (TPS).
- `:benchmarks` runs OpenJDK JMH microbenchmarks (`gradle :benchmarks:runJmh`).

## Compatibility Status
| Platform / Target | Status | Notes |
| :--- | :--- | :--- |
| Java 21 (OpenJDK 21.0.13) | **PASS** | Compiled with `-Xlint:all,-serial` |
| `:core` Unit, Concurrency & `jqwik` Suite | **PASS** | 9/9 tests passed (`gradle check`) |
| Paper `1.21.4` Live Server | **NOT TESTED** | Compiled against `paper-api:1.21.4-R0.1-SNAPSHOT`; requires live server run |
| Folia Live Server | **NOT TESTED** | `folia-supported: true` + `AsyncScheduler` + per-player synchronization; requires live Folia verification |
| Multi-Version Clients (`ViaVersion`) | **NOT TESTED** | Requires live multi-client test matrix |
