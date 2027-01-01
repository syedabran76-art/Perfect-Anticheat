# False-Positive Prevention & Punishment Policy

Legitimate-player protection takes precedence over aggressive detection.

## Core Safeguards
1. **Multi-Signal Independence (`EvidenceCorrelator`)**:
   - Violations are grouped into 5 independent `SignalFamily` channels (`MOVEMENT_KINEMATICS`, `COMBAT_KINEMATICS`, `COMBAT_CADENCE`, `NETWORK_TIMING`, `WORLD_INTERACTION`).
   - Same-family violations within `150ms` and burst duplicates within `20ms` are deduplicated.
   - `PunishmentManager` enforces `min-correlated-signals: 2` and `min-correlated-confidence: 0.78` before any kick or ban.
2. **Hard Caps & Safe Defaults**:
   - `Network.ProtocolSequence` is hard-capped against automatic punishment and defaults to `experimental: true`, `punish: "none"`.
   - New checks (`Movement.NoSlow`, `Movement.PhaseAndStep`, `Movement.Vehicle`) default to `experimental: true`, `punish: "none"`.
3. **Unloaded-Chunk & Incomplete-State Suppression**:
   - `CompensatedWorld.sampleCollision(...)` returns `incomplete = true` if any bounding-box corner falls in an unloaded chunk.
   - World-dependent checks immediately pass when `incomplete` is true.
4. **Graduated Enforcement & Auditability**:
   - `auto-kick.enabled` + `ban-on-kicks.enabled` (`3` kicks = ban by default, both toggleable in `config.yml` and `/perfectac`).
   - Every allow/reject decision is recorded in `PunishmentManager.PunishmentDecision` with its explicit reason code.
