package com.narostudios.perfectanticheat.api;

/**
 * Per-check runtime configuration controlling enablement, experimental status, setback behavior, and punishment threshold.
 *
 * @param enabled      whether the check is active
 * @param experimental whether the check is in shadow/experimental mode (alerts only; suppresses setbacks and punishments)
 * @param setback      whether violations may trigger a server-authoritative setback
 * @param maxVl        violation level threshold at which punishment escalation is triggered
 */
public record CheckConfig(
        boolean enabled,
        boolean experimental,
        boolean setback,
        double maxVl
) {
    public static final CheckConfig DEFAULT = new CheckConfig(true, false, true, 20.0);

    public CheckConfig {
        if (!Double.isFinite(maxVl) || maxVl <= 0.0) {
            throw new IllegalArgumentException("maxVl must be finite > 0.0");
        }
    }

    public static CheckConfig experimentalDefault(double maxVl) {
        return new CheckConfig(true, true, false, maxVl);
    }

    public CheckConfig withEnabled(boolean enabled) {
        return new CheckConfig(enabled, experimental, setback, maxVl);
    }
}
