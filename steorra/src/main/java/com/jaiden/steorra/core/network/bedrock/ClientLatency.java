package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.packet.NetworkStackLatencyPacket;
import java.util.concurrent.TimeUnit;

final class ClientLatency {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final long EXPIRY = 4 * SECOND;
    private static final int WINDOW = 10;
    private final long[] seconds = new long[WINDOW];
    private final long[] replies = new long[WINDOW];
    private final long[] gaps = new long[WINDOW];
    private final int[] expired = new int[WINDOW];
    private long sent, token, previousInput;
    private long lastEcho, lastReply;
    private boolean pending, started, hasInput;

    synchronized NetworkStackLatencyPacket probe(long now) {
        if (started && now - sent < SECOND) return null;
        if (pending) {
            if (now - sent < EXPIRY) return null;
            expired[slot(now)]++;
        }
        started = pending = true;
        sent = now;
        token = Math.max(token + 1_000_000L, TimeUnit.MILLISECONDS.toNanos(System.currentTimeMillis()));
        return new NetworkStackLatencyPacket(token, true);
    }

    synchronized void reply(long timestamp, long now) {
        if (!pending || timestamp != token || now - sent < 0) return;
        pending = false;
        lastEcho = Math.max(1, now - sent);
        lastReply = now;
        int index = slot(now);
        replies[index] = Math.max(replies[index], Math.max(1, now - sent));
    }

    synchronized void input(long now) {
        if (hasInput) {
            int index = slot(now);
            gaps[index] = Math.max(gaps[index], now - previousInput);
        }
        previousInput = now;
        hasInput = true;
    }

    synchronized void reset() {
        pending = started = hasInput = false;
        lastEcho = 0;
        java.util.Arrays.fill(seconds, Long.MIN_VALUE);
    }

    private int slot(long now) {
        long second = Math.floorDiv(now, SECOND);
        int index = Math.floorMod(second, WINDOW);
        if (seconds[index] != second) {
            seconds[index] = second;
            replies[index] = gaps[index] = expired[index] = 0;
        }
        return index;
    }

    synchronized String summary(long now) {
        long second = Math.floorDiv(now, SECOND);
        long peak = 0, gap = 0;
        int missed = 0;
        for (int i = 0; i < WINDOW; i++) {
            if (seconds[i] > second || seconds[i] <= second - WINDOW) continue;
            peak = Math.max(peak, replies[i]);
            gap = Math.max(gap, gaps[i]);
            missed += expired[i];
        }
        String wait = pending && now - sent >= SECOND ? " | Waiting " + duration(now - sent) : "";
        long latest = now - lastReply < WINDOW * SECOND ? lastEcho : 0;
        return "Bedrock 10s | Latest echo " + duration(latest) + " | Echo peak " + duration(peak) + " | Input gap peak " + duration(gap)
                + " | Unanswered " + missed + wait;
    }

    private static String duration(long nanos) {
        return nanos == 0 ? "n/a" : TimeUnit.NANOSECONDS.toMillis(nanos) + " ms";
    }
}
