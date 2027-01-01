# Compatibility Matrix

| Platform / Component | Version | Status | Verification Scope |
| --- | --- | --- | --- |
| Java Runtime (`:api`, `:core`, `:benchmarks`) | Java 21 | **VERIFIED** | Compiles, unit tests, JMH benchmarks |
| Java Runtime (`:paper`) | Java 25 | **VERIFIED** | Compiles, Paper integration tests, live Paper boot |
| Paper Server | `1.21.4` – `26.4-71` | **VERIFIED (Single-server)** | Live headless Paper `26.4-71` boot, PacketEvents hook, `/perfectac` commands |
| PacketEvents | `2.7.0` / `2.15.1` | **VERIFIED** | Netty listener registration, packet wrapper decoding, clean unload |
| ViaVersion / ViaBackwards | `5.13.2` | **VERIFIED (Server load)** | Co-loaded in Paper `26.4-71`; protocol version margins mapped |
| Folia | Regionized API | **PARTIAL / NOT LIVE-TESTED** | Uses `player.getScheduler().run(...)` & per-player isolated state; live multi-region multiplayer gameplay is **NOT TESTED** |
| Real Minecraft Clients (1.8–1.21.x / Modded) | Vanilla, Fabric, OptiFine | **NOT TESTED** | Live human/client packet capture in multiplayer is **NOT TESTED** |
| Geyser / Floodgate | Optional reflection | **EXPERIMENTAL / NOT TESTED** | `FloodgateApi` reflection present; live Bedrock gameplay is **NOT TESTED** |
