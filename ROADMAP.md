# Perfect Anticheat — Public Roadmap

- **Current (`0.1.0-alpha.6` — Pre-release)**:
  - Multi-module Java 21 / 25 + Gradle Kotlin DSL (`:api`, `:core`, `:paper`, `:benchmarks`), offline `admin-ui/`.
  - Per-player `CompensatedWorld` (bounded 256-chunk LRU, unloaded-chunk safety) & `CompensatedEntities` (20-snapshot RTT+jitter hitbox rewind) wired to `PacketEventsBridge`.
  - 16 checks across Movement, Combat, Network, and PlayerAction (`Movement.NoSlow`, `Movement.PhaseAndStep`, `Movement.Vehicle`, and `Network.ProtocolSequence` default to `experimental: true`, `punish: "none"`).
  - Enforced `min-correlated-signals: 2` punishment gate with `PunishmentDecision` audit reasons, independent `auto-kick`/`ban-on-kicks` toggles, and `0.03` position-compression uncertainty in `MovementPredictor`.
  - Verified: **47 / 47** JUnit 5 / `jqwik` / JSONL replay tests, OpenJDK JMH benchmarks (`1044.151 ns/op` movement), and repeatable Paper 26.4 server smoke harness (`./scripts/verify-live-paper.sh`, `Checks: 16`).
- **Next Priority — Real-Client & Multi-Region Folia Validation**:
  - Real Minecraft client gameplay soak testing (vanilla, modded Java, ViaVersion/ViaBackwards, and Geyser/Bedrock) and live multi-region Folia runtime verification (both currently **NOT TESTED**).
- **Beta Readiness Gate**:
  - Verified zero-FP regression across live-client gameplay corpus before promoting out of `alpha` pre-release.
