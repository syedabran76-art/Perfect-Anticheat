# Architecture Comparison: Perfect Anticheat vs. GrimAC

This document compares Perfect Anticheat's architecture against GrimAC (`GrimAnticheat/Grim`) from a clean-room systems engineering perspective. All implementations in Perfect Anticheat are written independently in Java 21/25 from public Minecraft protocol semantics.

## 1. Architectural Gap Analysis

| Subsystem | GrimAC Architectural Pattern | Perfect Anticheat (Prior Alpha) | Perfect Anticheat (Expanded Architecture) |
| :--- | :--- | :--- | :--- |
| **World Replication** | Per-player `CompensatedWorld` synced via transaction/chunk/block packets; handles ghost blocks and unloaded chunks. | Server-thread `PaperEnvironmentSampler` polling 4 AABB corners via Bukkit `World#getBlockAt` (1-tick lag, not packet-ordered). | Independent `CompensatedWorld` per-player bounded LRU chunk cache (`256` chunks max), `CompensatedChunk` 16×16×384 storage, chunk load/unload, single/multi-block updates, client place/break prediction, and `isChunkLoaded` uncertainty gating. |
| **Entity Replication** | `CompensatedEntities` tracking spawn/move/teleport/destroy/passengers with transaction-rewound hitboxes. | `PaperEnvironmentSampler` caching live Bukkit `BoundingBox` for nearby entities without historical rewind. | Independent `CompensatedEntities` per-player entity map (`TrackedEntity` with bounded `20`-frame ring buffer), spawn/move/teleport/destroy, vehicle/passenger links, version-aware dimensions, and RTT/jitter-compensated AABB rewind. |
| **Physics & Prediction** | `PredictionEngine` + `UncertaintyHandler` + `PointThreeEstimator` evaluating candidate movement vectors against world AABBs. | Envelope multipliers + vertical gravity residual across a single tick. | Multi-hypothesis `MovementPredictor` + `CollisionResolver` using `CompensatedWorld` AABBs (when loaded) + `PaperEnvironmentSampler` fallback, handling uncertainty (`0.03` position compression), head-hitters, step-up, surfaces, liquids, elytra, riptide, and vehicles. |
| **Evidence & Punishment** | Check-level buffers and configurable violation commands. | `EvidenceCorrelator` (5 `SignalFamily` groups, 20s exponential decay) + `PunishmentManager` enforcing `min-correlated-signals: 2` and `3 kicks = ban`. | Preserved and hardened with `PunishmentDecision` audit logging (recording exact allow/reject reason) and strict unloaded-world / incomplete-state suppression. |
| **Validation** | Unit tests + extensive multi-version live server soak corpus. | JUnit 5 + `jqwik` + JSONL `ReplayDatasetTest` + JMH + `./scripts/verify-live-paper.sh`. | Expanded JSONL replay datasets covering `CompensatedWorld` chunks, `CompensatedEntities` hitbox rewind, vehicles, elytra, inventory, and metrics (FPR, TPR, Precision, Recall). |

## 2. Clean-Room Implementation Architecture

```text
PacketEvents (Netty I/O)
   ├── Serverbound (Client -> Server): Move, Look, Attack, Place, Dig, Slot, Inventory, KeepAlive/Pong
   └── Clientbound (Server -> Client): Chunk Load/Unload, Block/MultiBlock Change, Entity Spawn/Move/TP/Destroy, Velocity, Teleport
          │
          ▼ (Strictly isolated from Bukkit APIs; per-player synchronized state)
PlayerStateEngine
   ├── CompensatedWorld (Bounded LRU chunks, BlockCategory, AABB collision & unloaded-chunk uncertainty)
   ├── CompensatedEntities (Bounded 20-frame TrackedEntity history, vehicles, RTT/jitter AABB rewind)
   ├── LatencyCompensator (Nonce-validated KeepAlive/Pong RTT & jitter)
   └── PacketReplayRecorder (Bounded ring buffer for JSON export & deterministic replay)
          │
          ▼
MovementPredictor + Checks (Movement, Combat, Packet, Interaction, Inventory, World)
          │
          ▼
EvidenceCorrelator (SignalFamily independence, 150ms same-family dedup, 20s decay, explainable confidence)
          │
          ▼
ViolationEngine & PunishmentManager (min-correlated-signals >= 2, audit reasons, Folia-safe schedulers)
```
