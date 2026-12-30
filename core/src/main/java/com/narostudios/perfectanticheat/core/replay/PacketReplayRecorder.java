package com.narostudios.perfectanticheat.core.replay;

import com.narostudios.perfectanticheat.api.PacketFrame;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Fixed-capacity ring buffer for deterministic packet-trace recording and offline replay debugging.
 */
public final class PacketReplayRecorder {
    private final PacketFrame[] buffer;
    private int head = 0;
    private int size = 0;

    public PacketReplayRecorder(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be > 0");
        }
        this.buffer = new PacketFrame[capacity];
    }

    public synchronized void record(PacketFrame frame) {
        Objects.requireNonNull(frame, "frame");
        buffer[head] = frame;
        head = (head + 1) % buffer.length;
        if (size < buffer.length) {
            size++;
        }
    }

    public synchronized List<PacketFrame> snapshot() {
        List<PacketFrame> out = new ArrayList<>(size);
        int start = (head - size + buffer.length) % buffer.length;
        for (int i = 0; i < size; i++) {
            out.add(buffer[(start + i) % buffer.length]);
        }
        return List.copyOf(out);
    }
}
