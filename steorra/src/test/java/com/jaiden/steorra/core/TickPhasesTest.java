package com.jaiden.steorra.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TickPhasesTest {
    @Test void preservesOrderAndTickNumber() {
        var calls = new ArrayList<String>();
        var phases = new TickPhases(() -> calls.add("prepare"), () -> calls.add("scheduler"),
                () -> calls.add("events"), n -> calls.add("blocks" + n), () -> calls.add("hazards"),
                () -> calls.add("projectiles"), () -> calls.add("chunks"), n -> calls.add("mobs" + n),
                () -> calls.add("extensions"), n -> calls.add("maintenance" + n), () -> calls.add("backup"));
        phases.run(20);
        assertEquals(List.of("prepare", "scheduler", "events", "blocks20", "hazards", "projectiles",
                "chunks", "mobs20", "extensions", "maintenance20", "backup"), calls);
        assertEquals(50_000_000L, TickEngine.TICK_INTERVAL_NS);
    }
}
