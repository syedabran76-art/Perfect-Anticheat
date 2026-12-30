package com.narostudios.perfectanticheat.api;

/**
 * Contract for all Perfect Anticheat detection checks.
 */
public interface Check {
    String name();

    CheckCategory category();

    CheckResult evaluate(PacketFrame current, PacketFrame previous, double estimatedRttMs);
}
