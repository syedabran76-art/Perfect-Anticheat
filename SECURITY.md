# Security Policy

## Reporting a Vulnerability
Please do **not** open a public GitHub issue for security vulnerabilities (packet DoS, bypasses, or permission flaws).
Report security issues privately to NARO STUDIOS (`syedabran76-art@users.noreply.github.com` or GitHub Security Advisories).

## Security Design Principles
- Non-finite packet coordinates (`NaN`/`±Infinity`) are rejected before state mutation.
- KeepAlive/Ping RTT samples require server-issued nonce correlation.
- `admin-ui/` operates offline on exported `/perfectac export <player>` JSON snapshots without opening unauthenticated server ports.
- `PerfectAnticheat` administrative commands require `perfectanticheat.admin`.
