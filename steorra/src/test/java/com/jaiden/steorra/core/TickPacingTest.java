package com.jaiden.steorra.core;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TickPacingTest {
    @Test
    void windowsWaitRechecksDeadlineAfterShortSleep() {
        var clock = new AtomicLong();
        var sleeps = new ArrayList<Long>();
        TickEngine.waitForTick(50_000_000L, clock::get, remaining -> {
            long millis = TickEngine.windowsSleepMillis(remaining);
            assertTrue(millis > 0);
            sleeps.add(millis);
            clock.addAndGet(millis * 1_000_000L);
        });
        assertEquals(List.of(49L, 1L), sleeps);
        assertEquals(50_000_000L, clock.get());
        assertEquals(1L, TickEngine.windowsSleepMillis(1));
    }

    @Test
    void lateWakeupDoesNotAddAnExtraSleep() {
        var clock = new AtomicLong();
        TickEngine.waitForTick(50_000_000L, clock::get, remaining -> clock.addAndGet(51_000_000L));
        TickEngine.waitForTick(50_000_000L, clock::get, remaining -> fail());
        assertEquals(51_000_000L, clock.get());
    }
}
