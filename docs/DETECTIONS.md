# Detections Registry

Perfect Anticheat runs 16 checks across 4 categories. Experimental checks default to `punish: "none"` (alert-only) until validated on real player traffic.

| Check ID | Category | Signal Family | Default Punish | Experimental | Notes |
| --- | --- | --- | --- | --- | --- |
| `Movement.Fly` | Movement | `MOVEMENT_KINEMATICS` | `kick` | `false` | Multi-trajectory vertical residual + 0.03 uncertainty |
| `Movement.Speed` | Movement | `MOVEMENT_KINEMATICS` | `kick` | `false` | Ice, slime, soul-sand, head-hitter, KB, TPS, RTT envelope |
| `Movement.NoFallJesus` | Movement | `MOVEMENT_KINEMATICS` | `kick` | `false` | Ground spoof & liquid-walk anomalies |
| `Movement.NoSlow` | Movement | `MOVEMENT_KINEMATICS` | `none` | `true` | Sustained speed during active `USE_ITEM` |
| `Movement.PhaseAndStep` | Movement | `MOVEMENT_KINEMATICS` | `none` | `true` | Solid-block phase & >0.60 step in `CompensatedWorld` |
| `Movement.Vehicle` | Movement | `MOVEMENT_KINEMATICS` | `none` | `true` | Boat/mount horizontal speed & hover via `VEHICLE_MOVE` |
| `Combat.ReachAndAura` | Combat | `COMBAT_KINEMATICS` | `kick` | `false` | Eye-to-AABB distance with RTT+jitter entity rewind |
| `Combat.AimAndGcd` | Combat | `COMBAT_KINEMATICS` | `kick` | `false` | GCD / sensitivity & impossible snap patterns |
| `Combat.MaceAndSwap` | Combat | `COMBAT_KINEMATICS` | `kick` | `false` | Mace smash / rapid slot-swap combat anomalies |
| `Combat.AutoClicker` | Combat | `COMBAT_CADENCE` | `kick` | `false` | Sustained high CPS & zero-variance click cadence |
| `Combat.Velocity` | Combat | `MOVEMENT_KINEMATICS` | `kick` | `false` | Server knockback response correlation |
| `Combat.Criticals` | Combat | `COMBAT_KINEMATICS` | `kick` | `false` | Impossible mini-jump / packet criticals |
| `Network.ProtocolSequence` | Network | `NETWORK_TIMING` | `none` | `true` | Hard-capped alert-only; finite coordinates & valid framing |
| `Network.TimingAnomaly` | Network | `NETWORK_TIMING` | `kick` | `false` | Sustained timer acceleration / packet burst rate |
| `Network.FakeLagAndBlink` | Network | `NETWORK_TIMING` | `kick` | `false` | Delayed movement bursts vs KeepAlive/Ping RTT |
| `Player.ActionSequence` | Player | `WORLD_INTERACTION` | `kick` | `false` | Invalid digging / placement / inventory action sequences |
