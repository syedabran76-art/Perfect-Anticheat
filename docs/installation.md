# Installation Guide

## Requirements
- **Java 21** (OpenJDK / Temurin)
- **Paper 1.21.4** (other versions and Folia are not yet live-server verified)
- **PacketEvents 2.7.0** (`packetevents` plugin installed in `plugins/`)

## Steps
1. Build the release-candidate JAR:
   ```bash
   gradle check :paper:jar --no-daemon
   ```
2. Copy `paper/build/libs/PerfectAnticheat-0.1.0-SNAPSHOT.jar` and `PacketEvents` into your server's `plugins/` folder.
3. Start the server. Optionally place `plugins/PerfectAnticheat/config.properties` (generated via `admin-ui/index.html`) to customize thresholds.
