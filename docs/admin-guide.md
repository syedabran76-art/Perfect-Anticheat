# Administrator Guide

## Commands (`/perfectac`)
Requires permission `perfectanticheat.admin` (default: `op`).

- `/perfectac status` — Shows active tracked players, registered checks, and recent alert count.
- `/perfectac alerts` — Lists the 5 most recent `ViolationEvent` alerts.
- `/perfectac profile <player>` — Displays RTT, jitter, air ticks, CPS, and per-check VL.
- `/perfectac check <name> <on|off>` — Dynamically enables or disables a check at runtime.
- `/perfectac export <player>` — Writes a privacy-safe JSON trace to `plugins/PerfectAnticheat/exports/<uuid>.json` for inspection in `admin-ui/index.html`.
