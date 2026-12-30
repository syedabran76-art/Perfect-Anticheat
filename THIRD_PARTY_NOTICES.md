# Third-Party Notices (`THIRD_PARTY_NOTICES.md`)

Perfect Anticheat uses or compiles against the following third-party software components. Each third-party component retains its original copyright, license, and terms.

| Component | Coordinate / Source | Scope | License |
| :--- | :--- | :--- | :--- |
| **Paper API** | `io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT` (`https://papermc.io`) | `:paper` (`compileOnly`) | **GNU General Public License v3.0 (`GPL-3.0`)** |
| **PacketEvents (Spigot)** | `com.github.retrooper:packetevents-spigot:2.7.0` (`https://github.com/retrooper/packetevents`) | `:paper` (`compileOnly`) | **GNU General Public License v3.0 (`GPL-3.0`)** |
| **OpenJDK JMH** | `org.openjdk.jmh:jmh-core:1.37`, `jmh-generator-annprocess:1.37` | `:benchmarks` | **GNU General Public License v2.0 with Classpath Exception (`GPL-2.0-CPE`)** |
| **JUnit 5 (Jupiter & Platform)** | `org.junit.jupiter:junit-jupiter:5.11.4`, `org.junit.platform:junit-platform-launcher:1.11.4` | Test-only (`:api`, `:core`, `:paper`) | **Eclipse Public License v2.0 (`EPL-2.0`)** |
| **jqwik** | `net.jqwik:jqwik:1.9.2` | Test-only (`:core`) | **Eclipse Public License v2.0 (`EPL-2.0`)** |
| **Tailwind CSS** | `https://www.gstatic.com/antigravity/web/dev/tailwindcss.min.js` | `admin-ui/index.html` | **MIT License** |
| **Gradle** | `https://gradle.org` | Build tool | **Apache License 2.0** |
