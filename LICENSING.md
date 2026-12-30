# Licensing Overview (`LICENSING.md`)

> **Status**: **PROPOSED — Pending Founder Legal Review** (Current published `LICENSE` on commit `fb32465` is `GPL-3.0`).

## 1. Source-Available vs. Open-Source
**Perfect Anticheat** is intended to be **source-available**, **not** open-source (OSI-approved) software:
- **Publicly Viewable**: Source code in this repository may be viewed on GitHub for transparency, security inspection, and learning.
- **Proprietary Rights Reserved**: Under the proposed **NARO STUDIOS PROPRIETARY LICENSE (NSPL) v1.0** (`LICENSE.NSPL-v1.0.PROPOSED`), viewing the source code does **not** grant any general license to copy, modify, redistribute, resell, sublicense, or commercially exploit the software.
- **Commercial & Custom Licensing**: Any commercial use, redistribution, or production deployment outside explicitly permitted evaluation requires prior **written authorization** from **NARO STUDIOS** (`syedabran76-art@users.noreply.github.com` / GitHub `@syedabran76-art`).

## 2. Third-Party Dependencies & GPL-3.0 Boundary
- All third-party dependencies retain their original licenses and notices (see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).
- As documented in [LICENSING_AUDIT.md](LICENSING_AUDIT.md), `:paper` currently compiles against `paper-api` (`GPL-3.0`) and `packetevents-spigot` (`GPL-3.0`). Before enforcing NSPL v1.0 on any distributed `:paper` binary, NARO STUDIOS must resolve the `GPL-3.0` copyleft boundary for `:paper` (while `:api` and `:core` have zero GPL runtime dependencies).
- Commit `fb32465` remains irrevocably available under `GPL-3.0` to prior recipients under the terms of `GPL-3.0`.
