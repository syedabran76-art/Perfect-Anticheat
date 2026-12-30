package com.narostudios.perfectanticheat.core.replay;

import com.narostudios.perfectanticheat.api.PacketFrame;
import com.narostudios.perfectanticheat.api.PlayerProfileSnapshot;
import com.narostudios.perfectanticheat.api.ViolationEvent;

import java.util.List;
import java.util.Map;

/**
 * Exports privacy-safe JSON diagnostic snapshots for offline JUnit regression and admin-ui inspection.
 */
public final class DebugSnapshot {
    private DebugSnapshot() {
    }

    public static String toJson(PlayerProfileSnapshot profile, List<ViolationEvent> alerts) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("{\n");
        sb.append("  \"playerId\": \"").append(esc(profile.playerId().toString())).append("\",\n");
        sb.append("  \"playerName\": \"").append(esc(profile.playerName())).append("\",\n");
        sb.append("  \"estimatedRttMs\": ").append(String.format(java.util.Locale.ROOT, "%.2f", profile.estimatedRttMs())).append(",\n");
        sb.append("  \"jitterMs\": ").append(String.format(java.util.Locale.ROOT, "%.2f", profile.jitterMs())).append(",\n");
        sb.append("  \"airTicks\": ").append(profile.airTicks()).append(",\n");
        sb.append("  \"recentCps\": ").append(profile.recentClicksPerSecond()).append(",\n");

        sb.append("  \"violationLevels\": {");
        int i = 0;
        for (Map.Entry<String, Double> e : profile.checkViolationLevels().entrySet()) {
            if (i++ > 0) sb.append(", ");
            sb.append("\"").append(esc(e.getKey())).append("\": ").append(String.format(java.util.Locale.ROOT, "%.2f", e.getValue()));
        }
        sb.append("},\n");

        sb.append("  \"alerts\": [\n");
        for (int a = 0; a < alerts.size(); a++) {
            ViolationEvent v = alerts.get(a);
            sb.append("    {\"check\": \"").append(esc(v.checkName()))
              .append("\", \"category\": \"").append(v.category().name())
              .append("\", \"vl\": ").append(String.format(java.util.Locale.ROOT, "%.2f", v.totalViolationLevel()))
              .append(", \"confidence\": ").append(String.format(java.util.Locale.ROOT, "%.2f", v.confidence()))
              .append(", \"evidence\": \"").append(esc(v.evidence()))
              .append("\", \"timestamp\": \"").append(v.timestamp().toString()).append("\"}");
            if (a + 1 < alerts.size()) sb.append(",");
            sb.append("\n");
        }
        sb.append("  ],\n");

        sb.append("  \"frames\": [\n");
        List<PacketFrame> frames = profile.recentFrames();
        for (int f = 0; f < frames.size(); f++) {
            PacketFrame fr = frames.get(f);
            sb.append("    {\"seq\": ").append(fr.sequenceId())
              .append(", \"type\": \"").append(fr.type().name())
              .append("\", \"x\": ").append(String.format(java.util.Locale.ROOT, "%.3f", fr.x()))
              .append(", \"y\": ").append(String.format(java.util.Locale.ROOT, "%.3f", fr.y()))
              .append(", \"z\": ").append(String.format(java.util.Locale.ROOT, "%.3f", fr.z()))
              .append(", \"yaw\": ").append(String.format(java.util.Locale.ROOT, "%.2f", fr.yaw()))
              .append(", \"pitch\": ").append(String.format(java.util.Locale.ROOT, "%.2f", fr.pitch()))
              .append(", \"onGround\": ").append(fr.onGround()).append("}");
            if (f + 1 < frames.size()) sb.append(",");
            sb.append("\n");
        }
        sb.append("  ]\n}");
        return sb.toString();
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
