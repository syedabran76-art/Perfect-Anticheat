# Configuration Guide

Perfect Anticheat uses `plugins/PerfectAnticheat/config.yml` on Paper servers (sourced from `paper/src/main/resources/config.yml`). Color formatting supports legacy `&` color codes via Adventure `LegacyComponentSerializer`.

## Branding & Banners

### `prefix` & `terminal-logo`
| Key | Default | Description |
| :--- | :--- | :--- |
| `config-version` | `1` | Internal configuration schema version |
| `prefix` | `"&8[&bPerfectAC&8]&r "` | Global chat/console prefix for alerts, command replies, and banners |
| `terminal-logo.enabled` | `true` | Prints the 72-column NARO STUDIOS ASCII logo to the server console on plugin enable |

### `chat-protection-banner`
| Key | Default | Description |
| :--- | :--- | :--- |
| `enabled` | `true` | Enables server protection notices |
| `on-enable` | `true` | Logs the protection notice to console on enable |
| `on-join` | `true` | Sends the protection notice to players on join |
| `delay-ticks` | `20` | Delay in ticks before sending the join banner |
| `message` | `"&8[&bPerfectAC&8] &fThis server is protected by &bPerfect Anticheat &7(NARO STUDIOS)"` | Banner message text |

## Staff Alerts (`alerts`)
| Key | Default | Description |
| :--- | :--- | :--- |
| `enabled-by-default` | `true` | Automatically enables live alerts for staff with `perfectanticheat.alerts` |
| `console-alerts` | `true` | Mirrors staff alerts to the server console |
| `min-confidence` | `0.55` | Minimum detection confidence (`0.0`–`1.0`) required to emit an alert |
| `format` | `"{prefix}&f{player} &7failed &b{check}{exp} &8(&eVL {vl}&7/{max_vl} &8\| &7Conf {confidence}% &8\| &7{ping}ms &8\| &7TPS {tps}&8)"` | Alert message format |
| `clickable-profile` | `true` | Makes alert messages clickable to run `/perfectac profile <player>` |

## Graduated Punishments (`punishments`)
| Key | Default | Description |
| :--- | :--- | :--- |
| `enabled` | `true` | Enables automated kick/ban escalation |
| `min-correlated-confidence` | `0.70` | Minimum correlated confidence required before executing a punishment |
| `min-correlated-signals` | `2` | Minimum correlated signals required before punishing |
| `allow-experimental-punish` | `false` | Whether checks marked `experimental: true` can trigger punishments |
| `kicks-before-ban` | `3` | Number of anticheat kicks before escalating to a ban |
| `reset-kicks-on-ban` | `true` | Resets the player's stored kick count after a ban is executed |
| `kick-storage` | `"yaml"` | Storage backend for persisted player kick counts |
| `kick-message` | Multi-line formatted kick screen | Supports `{reason}`, `{check}`, `{vl}`, `{kicks}`, `{kicks_before_ban}` |
| `ban-command` | `"ban {player} {reason}"` | Console command executed when kick threshold is reached |
| `ban-reason` | `"[PerfectAC] Unfair Advantage ({check} \| VL {vl})"` | Reason passed into `{reason}` of `ban-command` |
| `broadcast-kick` | `enabled: true`, `staff-only: false` | Broadcasts kick notice using `broadcast-kick.message` |
| `broadcast-ban` | `enabled: true`, `staff-only: false` | Broadcasts ban notice using `broadcast-ban.message` |

## False-Positive Protections (`protections`)
- **`latency-compensation`**: `enabled: true`, `max-compensation-ms: 350.0`, `max-punish-ping-ms: 450`, `jitter-buffer-multiplier: 1.25`
- **`tps-protection`**: `enabled: true`, `min-tps-for-checks: 16.5`, `min-tps-for-punish: 18.0`, `max-mspt-for-punish: 60.0`
- **`knockback-grace`**: `enabled: true`, `ticks: 12`, `velocity-packet-buffer: true`
- **`environment-margins`**: `ice-grace-ticks: 15`, `slime-grace-ticks: 15`, `climbable-grace-ticks: 8`, `liquid-exit-grace-ticks: 10`, `elytra-firework-grace-ticks: 20`
- **`viaversion`**: `enabled: true`, `legacy-1-8-hitbox-margin: 0.10`, `legacy-1-8-movement-margin: 0.03`, `modern-movement-margin: 0.005`

## Per-Check Configuration (`checks`)
Every registered check supports `enabled`, `max-vl`, `setback`, `punish` (`kick` | `ban` | `none`), `experimental`, and `vl-decay`:

| Category | Check ID | Config Path | Defaults (`max-vl` / `setback` / `punish` / `experimental` / `vl-decay`) | Extra Keys |
| :--- | :--- | :--- | :--- | :--- |
| Combat | `Combat.ReachAndAura` | `checks.combat.reach-and-aura` | `12.0` / `false` / `kick` / `false` / `0.25` | `max-reach-blocks: 3.15` |
| Combat | `Combat.AutoClicker` | `checks.combat.auto-clicker` | `10.0` / `false` / `kick` / `false` / `0.30` | `max-cps: 20` |
| Combat | `Combat.Velocity` | `checks.combat.velocity` | `10.0` / `false` / `kick` / `false` / `0.25` | — |
| Combat | `Combat.Criticals` | `checks.combat.criticals` | `10.0` / `false` / `kick` / `false` / `0.25` | — |
| Combat | `Combat.AimAndGcd` | `checks.combat.aim-and-gcd` | `12.0` / `false` / `kick` / `false` / `0.25` | — |
| Combat | `Combat.MaceAndSwap` | `checks.combat.mace-and-swap` | `8.0` / `false` / `kick` / `false` / `0.25` | — |
| Movement | `Movement.Fly` | `checks.movement.fly` | `10.0` / `true` / `kick` / `false` / `0.25` | — |
| Movement | `Movement.Speed` | `checks.movement.speed` | `12.0` / `true` / `kick` / `false` / `0.25` | `max-horizontal-speed-per-tick: 0.72` |
| Movement | `Movement.NoFallJesus` | `checks.movement.nofall-and-jesus` | `10.0` / `true` / `kick` / `false` / `0.25` | — |
| Network | `Network.ProtocolSequence` | `checks.network.protocol-sequence` | `8.0` / `true` / `kick` / `false` / `0.35` | — |
| Network | `Network.TimingAnomaly` | `checks.network.timing-anomaly` | `12.0` / `true` / `kick` / `true` / `0.25` | — |
| Network | `Network.FakeLagAndBlink` | `checks.network.fake-lag-and-blink` | `10.0` / `true` / `kick` / `false` / `0.25` | — |
| Player Action | `PlayerAction.ScaffoldAndInventory` | `checks.player-action.scaffold-and-inventory` | `10.0` / `true` / `kick` / `true` / `0.25` | — |

## Diagnostics (`diagnostics`)
| Key | Default | Description |
| :--- | :--- | :--- |
| `replay-buffer-capacity` | `256` | Per-player ring-buffer frame capacity (`>= 16`) |
| `auto-snapshot-on-punish` | `true` | Automatically writes a `DebugSnapshot` export when a punishment executes |
| `debug-mode` | `false` | Enables verbose diagnostic logging |

> **Core Standalone Note**: For `:core`-only or offline `admin-ui/index.html` workflows, `AnticheatConfig.fromProperties` also supports `config.properties` (`maxHorizontalSpeedPerTick`, `maxReachBlocks`, `maxLatencyCompensationMs`, `violationDecayPerSecond`, `alertThreshold`, `minCorrelatedConfidence`, `maxClicksPerSecond`, `replayBufferCapacity`, `disabledChecks`).
