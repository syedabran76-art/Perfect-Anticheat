# Architecture

Perfect Anticheat is organized as a multi-module Gradle project separating transport-agnostic core logic from the Paper/Folia runtime:

```
+-------------------------------------------------------------------+
| :paper (Paper 26.4 / Folia / PacketEvents 2.7.0+ / ViaVersion)    |
|  - PacketEventsBridge: Netty packet decode + world/entity feed    |
|  - PaperEnvironmentSampler: Region-safe Bukkit environment state  |
|  - PunishmentManager: Graduated kick/ban + PunishmentDecision log |
|  - AlertManager & PerfectCommand: Admin alerts + /perfectac       |
+-------------------------------------------------------------------+
                                  |
                                  v
+-------------------------------------------------------------------+
| :core (Java 21, zero Bukkit dependencies)                         |
|  - PacketEngine: Synchronized per-player pipeline                 |
|  - PlayerStateEngine: LatencyCompensator, Replay, World, Entities |
|  - CompensatedWorld: Bounded LRU (256 chunks, 16x16x384 sections) |
|  - CompensatedEntities: Bounded (1024) + 20-snapshot RTT rewind   |
|  - MovementPredictor: Multi-trajectory residual + 0.03 uncertainty|
|  - 16 Checks (Movement, Combat, Network, Player)                  |
|  - EvidenceCorrelator: 5 independent SignalFamily channels        |
+-------------------------------------------------------------------+
                                  |
                                  v
+-------------------------------------------------------------------+
| :api (Java 21 contracts & immutable records)                      |
|  - Check, CheckResult, CheckCategory, PacketFrame, PacketType     |
|  - EnvironmentContext, CollisionContext, ViolationEvent           |
+-------------------------------------------------------------------+
```

## Thread Safety & Region Isolation

- Netty I/O threads only touch per-player `PlayerState` (synchronized on the player's own state instance) and never mutate Bukkit worlds or entities.
- World and entity state seen by the client is replicated per-player in `CompensatedWorld` and `CompensatedEntities` from outbound server packets (`CHUNK_DATA`, `UNLOAD_CHUNK`, `BLOCK_CHANGE`, `MULTI_BLOCK_CHANGE`, `RESPAWN`, `SPAWN_ENTITY`, `ENTITY_RELATIVE_MOVE`, `ENTITY_TELEPORT`, `DESTROY_ENTITIES`, `SET_PASSENGERS`).
- When any bounding-box corner lies in an unloaded chunk (`WorldSample.incomplete() == true`), world-dependent checks immediately pass rather than guessing.
- Movement setbacks and punishments are dispatched on the player's Folia entity scheduler (`player.getScheduler().run(...)`).
