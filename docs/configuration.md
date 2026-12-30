# Configuration Guide

Place `config.properties` inside `plugins/PerfectAnticheat/config.properties` (or generate it via `admin-ui/index.html`):

| Key | Default | Description |
| :--- | :--- | :--- |
| `maxHorizontalSpeedPerTick` | `0.72` | Base horizontal sprint-jump threshold before environment/RTT multipliers |
| `maxReachBlocks` | `3.15` | Base survival reach threshold before RTT compensation |
| `maxLatencyCompensationMs` | `350.0` | Maximum RTT compensation window (ms) |
| `violationDecayPerSecond` | `0.25` | Violation level decay rate per second |
| `alertThreshold` | `5.0` | Minimum correlated VL before emitting `ViolationEvent` |
| `minCorrelatedConfidence` | `0.65` | Minimum confidence after jitter/TPS dampening |
| `maxClicksPerSecond` | `20` | Attack cadence threshold for `Combat.AutoClicker` |
| `replayBufferCapacity` | `256` | Per-player ring-buffer frame capacity (`>= 16`) |
| `disabledChecks` | `""` | Comma-separated check names to disable |
