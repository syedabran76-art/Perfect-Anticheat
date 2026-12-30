# Perfect Anticheat — Public Roadmap

- **M0 / M1 (Current — `0.1.0-SNAPSHOT`)**:
  - Multi-module Java 21 + Gradle Kotlin DSL (`:api`, `:core`, `:paper`, `:benchmarks`).
  - Core engines: `PacketEngine`, `PlayerStateEngine`, `MovementPredictor`, `CombatAnalyzer`, `LatencyCompensator`, `EvidenceCorrelator`, `ViolationEngine`, `PacketReplayRecorder`, `DebugSnapshot`, `AnticheatConfig`.
  - Paper `1.21` + `PacketEvents` adapter, `/perfectac` commands, and local `admin-ui/`.
  - Automated JUnit 5 + `jqwik` tests and OpenJDK JMH benchmark suite.
- **M2 (Live Paper Server Corpus & Folia Validation)**:
  - Live Paper `1.21.4` and Folia server testing across normal gameplay, ice/slime/water, elytra, and knockback.
  - World block/collision sampler wired to Paper chunk/region APIs.
- **M3 (Beta Release Preparation)**:
  - Tuned multi-tick check thresholds, expanded replay corpus, and Founder-approved release candidate.
