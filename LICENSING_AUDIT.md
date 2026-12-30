# Perfect Anticheat — Licensing & Legal Audit (`LICENSING_AUDIT.md`)

> **Audit Date**: 2026-12-30  
> **Founder Decision**: **OPTION C — KEEP THE `:paper` PLUGIN `GPL-3.0` FOR NOW**  
> **Repository**: `syedabran76-art/Perfect-Anticheat` (Local: `/home/antigravity/syedabran76-art/Perfect-Anticheat`)  
> **Status**: **DRAFT FOR FOUNDER LEGAL REVIEW — `LICENSE` REMAINS `GPL-3.0`; NO NSPL PUBLISHED OR ENFORCED**

---

## 1. Founder Decision & Preserved Rights

1. **Preserve `GPL-3.0` `LICENSE`**: Root `LICENSE` remains `GPL-3.0`, and historical commit `fb32465` remains irrevocably available under `GPL-3.0` to prior recipients.
2. **Keep `:paper` Under `GPL-3.0`**: `:paper` (`PerfectAnticheatPlugin`) links against `paper-api` (`GPL-3.0`) and `packetevents-spigot` (`GPL-3.0`) and remains `GPL-3.0`.
3. **Investigate NSPL Independently**: `:api`, `:core`, `admin-ui/`, and documentation are evaluated for future NSPL v1.0 **without assuming** Gradle module separation alone establishes legal independence.
4. **No Premature Enforcement**: `LICENSE.NSPL-v1.0.PROPOSED` is **not** enforced or pushed.

---

## 2. Architecture & Dependency Relationship Diagram

```mermaid
flowchart TD
    API[":api (Zero runtime deps / EPL-2.0 test)"]
    CORE[":core (Zero runtime deps / EPL-2.0 test)"]
    ADMIN["admin-ui/ (MIT Tailwind CSS)"]
    DOCS["Docs & Creative Assets"]
    BENCH[":benchmarks (JMH GPL-2.0-CPE)"]
    PAPER[":paper (GPL-3.0 Adapter)"]
    PAPERAPI["paper-api 1.21.4 (GPL-3.0)"]
    PE["packetevents-spigot 2.7.0 (GPL-3.0)"]

    CORE -->|"compile/api"| API
    BENCH -->|"compile"| CORE
    BENCH -->|"compile"| API
    PAPER -->|"compile/implementation"| CORE
    PAPER -->|"compile/implementation"| API
    PAPER -->|"compileOnly (GPL-3.0)"| PAPERAPI
    PAPER -->|"compileOnly (GPL-3.0)"| PE
```

---

## 3. Component-Level Licensing Matrix

| Component | Original Owner | Direct Dependencies | Transitive / Runtime Risk | Current License | Future NSPL Feasibility |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`:api`** | NARO STUDIOS (Syed Abran) | None at runtime (`junit-jupiter` `EPL-2.0` test-only) | Clean if distributed separately | `GPL-3.0` (repo root) | **High** (if distributed independently of `:paper`) |
| **`:core`** | NARO STUDIOS (Syed Abran) | `:api` (`junit-jupiter`, `jqwik` `EPL-2.0` test-only) | Clean if not combined into `:paper` JAR | `GPL-3.0` (repo root) | **High** (if distributed as standalone service/SDK) |
| **`:paper`** | NARO STUDIOS (Syed Abran) | `:api`, `:core`, `paper-api` (`GPL-3.0`), `packetevents-spigot` (`GPL-3.0`) | **Direct GPL-3.0 copyleft** | **`GPL-3.0` (Locked)** | **Not Feasible** without separate-process boundary or written exceptions |
| **`:benchmarks`** | NARO STUDIOS (Syed Abran) | `:api`, `:core`, JMH (`GPL-2.0-CPE`) | Classpath exception isolates `:api`/`:core`; benchmark JAR carries JMH notice | `GPL-3.0` (repo root) | **Medium** (internal dev tool; retain `GPL-2.0-CPE` notice) |
| **`admin-ui/`** | NARO STUDIOS (Syed Abran) | Tailwind CSS (`MIT`) | Independent static web UI | `GPL-3.0` (repo root) | **High** (independent web UI) |
| **`docs/` & Brand** | NARO STUDIOS (Syed Abran) | None | Independent documentation & SVG assets | `GPL-3.0` (repo root) | **High** (copyrighted NARO assets) |

---

## 4. Remaining Legal Uncertainties

1. **Combined Plugin JAR vs. Gradle Module Split**: Splitting `:api`, `:core`, and `:paper` in Gradle does **not** by itself avoid `GPL-3.0` if they are packaged into a single shaded Paper plugin JAR or run in the same JVM as `GPL-3.0` `paper-api`/`packetevents`.
2. **Dynamic Java Linking & `GPL-3.0` Derivative Work Scope**: Whether loading a proprietary `:core` JAR inside a `GPL-3.0` `:paper` plugin JVM constitutes a single combined work under `GPL-3.0` is legally contested and high-risk.
3. **Bukkit/Paper Plugin Ecosystem Interpretation**: PaperMC/Bukkit plugins calling `org.bukkit.*` / `io.papermc.*` APIs are widely treated by the ecosystem as `GPL-3.0`-bound when distributed.
4. **Separate-Process Boundary**: Running proprietary detection/analytics in an **out-of-process** daemon/service over a documented IPC/HTTP/gRPC wire protocol is the cleanest legal separation, but adds latency/ops overhead that must be benchmarked.

See `/home/antigravity/projects/perfect-anticheat/quality/proprietary-feasibility-report.md` for the joint Engineering & Security feasibility analysis.
