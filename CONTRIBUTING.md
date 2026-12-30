# Contributing to Perfect Anticheat

Thank you for your interest in contributing to **Perfect Anticheat** (NARO STUDIOS).

## Development Requirements
- **Java 21** (OpenJDK / Temurin)
- **Gradle 8.8+**

## Workflow
1. Fork or create a feature/fix branch (`feat/...`, `fix/...`) — never commit directly to `main`.
2. Ensure all code compiles cleanly with `-Xlint:all,-serial` and passes `gradle check`.
3. Add JUnit 5 / `jqwik` unit and regression tests for any new check or false-positive fix.
4. Keep `:api` and `:core` free of Paper/Bukkit dependencies.
5. Do not include secrets, tokens, or proprietary competitor code.
