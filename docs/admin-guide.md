# Administrator Guide

## Commands (`/perfectac`)
All administrative commands live under `/perfectac`. Grant `perfectanticheat.admin` (default: `op`) for full access, or assign subcommand permissions individually:

| Command | Permission | Description |
| :--- | :--- | :--- |
| `/perfectac reload` | `perfectanticheat.reload` | Reloads `plugins/PerfectAnticheat/config.yml` and updates check/protection/punishment settings at runtime. |
| `/perfectac alerts` | `perfectanticheat.alerts` | Toggles live staff violation alerts for the executing player. |
| `/perfectac checks [checkId] [on\|off]` | `perfectanticheat.checks` | Lists all 10 registered checks and their states, or enables/disables a specific `checkId` at runtime. |
| `/perfectac kicks <player>` | `perfectanticheat.kicks` | Displays the player's current anticheat kick count toward `punishments.kicks-before-ban`. |
| `/perfectac resetkicks <player>` | `perfectanticheat.resetkicks` | Resets the player's stored anticheat kick count to `0`. |
| `/perfectac profile <player>` | `perfectanticheat.profile` | Displays live RTT, jitter, air ticks, CPS, and per-check violation levels (VL). |
| `/perfectac status` | `perfectanticheat.status` | Shows active tracked players, registered checks, and recent alert count. |
| `/perfectac export <player>` | `perfectanticheat.export` | Writes a privacy-safe JSON trace to `plugins/PerfectAnticheat/exports/<uuid>.json` for inspection in `admin-ui/index.html`. |

## Registered Check IDs
- **Combat**: `Combat.ReachAndAura`, `Combat.AutoClicker`, `Combat.Velocity`, `Combat.Criticals`
- **Movement**: `Movement.Fly`, `Movement.Speed`, `Movement.NoFallJesus`
- **Player Action**: `PlayerAction.ScaffoldAndInventory`
- **Network**: `Network.ProtocolSequence`, `Network.TimingAnomaly`

## Graduated Kick-before-Ban Escalation
When `punishments.enabled` is `true` and a non-experimental check (or experimental check when `allow-experimental-punish: true`) exceeds `max-vl` with correlated confidence `>= min-correlated-confidence` (default `0.70`), Perfect Anticheat kicks the player and increments their persisted kick counter. Once the counter reaches `kicks-before-ban` (default `3`), `ban-command` is executed and the counter resets if `reset-kicks-on-ban` is `true`.
