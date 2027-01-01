# Performance & JMH Benchmarks

## Methodology
Benchmarked with OpenJDK JMH `1.37` (`-wi 2 -i 3 -f 1 -tu ns -bm avgt`) on JDK `21.0.13` (`OpenJDK 64-Bit Server VM`) in the container environment:

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 gradle :benchmarks:runJmh --no-daemon --console=plain
```

## Measured Results (16 Active Checks)
| Benchmark | Mode | Score | Error (99.9%) | Units |
| --- | --- | --- | --- | --- |
| `PacketEngineBenchmark.processLegitMovementPacket` | `avgt` | `1044.151` | `± 261.653` | `ns/op` |
| `PacketEngineBenchmark.processLegitCombatAndRotation` | `avgt` | `3922.525` | `± 37254.406` | `ns/op` |
| `PacketEngineBenchmark.processMultiPlayer100Players` | `avgt` | `7189.652` | `± 6231.129` | `ns/op` |

## Memory & Allocation Bounds
- `CompensatedWorld`: bounded LRU cache (`MAX_CHUNKS = 256`), lazy 4 KiB `byte[4096]` chunk sections (`AIR` sections allocate `0` bytes).
- `CompensatedEntities`: bounded map (`MAX_ENTITIES = 1024`), bounded `20`-snapshot `ArrayDeque` ring buffer per entity.
- `PacketReplayRecorder`: bounded ring buffer (`replay-buffer-capacity: 256`).
- `PlayerStateEngine`: `pendingPings` bounded to `64`; all volatile per-player state cleaned on `onUserDisconnect`.
