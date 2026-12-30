# Installation Guide

## Requirements
- **Java 25** for running Paper `26.4` (`:paper` targets Java `25`; `:api`, `:core`, `:benchmarks` target Java `21`)
- **Paper `26.4`** (`26.4.1.build.94-beta`, `api-version: "26.4"`; live-server lifecycle verified on Paper `26.4` build `71`; Folia is not yet live-server verified)
- **PacketEvents `2.15.1`** (`packetevents` plugin required in `plugins/`)
- **Optional Multi-Version Plugins** (`load: BEFORE`, `required: false`): `ViaVersion` (`5.13.2`), `ViaBackwards` (`5.13.2`), `ViaRewind` (enables protocol-aware detection via `EnvironmentContext.clientProtocolVersion`)

## Steps
1. Build the release-candidate JAR:
   ```bash
   gradle check :paper:jar --no-daemon --console=plain
   ```
2. Copy `paper/build/libs/PerfectAnticheat-0.1.0-SNAPSHOT.jar` and `PacketEvents` (`2.15.1`) — plus optional `ViaVersion` / `ViaBackwards` / `ViaRewind` — into your server's `plugins/` folder.
3. Start the server. Optionally place `plugins/PerfectAnticheat/config.properties` (generated via `admin-ui/index.html`) to customize thresholds.
