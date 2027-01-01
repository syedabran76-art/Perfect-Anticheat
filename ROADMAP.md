# Perfect Anticheat — Public Roadmap

- **Current (`0.1.0-alpha.5` — Pre-release)**:
  - Multi-module Java 21 / 25 + Gradle Kotlin DSL (`:api`, `:core`, `:paper`, `:benchmarks`), offline `admin-ui/`.
  - Core engines: `PacketEngine`, `PlayerStateEngine`, collision-aware `MovementPredictor` (`CollisionContext`), `CombatAnalyzer`, `LatencyCompensator`, temporal/family-independent `EvidenceCorrelator`, `ViolationEngine`, `PacketReplayRecorder`, `DebugSnapshot`.
  - Paper `26.4` + `PacketEvents 2.15.1` (+ optional `ViaVersion`/`ViaBackwards 5.13.2`), `/perfectac` admin suite, independent `auto-kick`/`ban-on-kicks` toggles, and enforced `min-correlated-signals: 2` punishment gate.
  - Verified: **42 / 42** JUnit 5 / `jqwik` / JSONL replay tests, OpenJDK JMH benchmarks, and repeatable Paper 26.4 server smoke harness (`./scripts/verify-live-paper.sh`).
- **Next Priority — Per-Player World Replication & Real-Client / Folia Validation** *(prioritized over adding more checks)*:
  - Full per-player block/chunk/entity world replication for deterministic 1:1 movement and combat simulation.
  - Real Minecraft client gameplay soak testing (vanilla, modded Java, ViaVersion/ViaBackwards, and Geyser/Bedrock) and live multi-region Folia runtime verification (both currently **NOT TESTED**).
- **Beta Readiness Gate**:
  - Verified zero-FP regression across live-client gameplay corpus before promoting out of `alpha` pre-release.
