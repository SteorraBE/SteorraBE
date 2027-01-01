package com.jaiden.steorra.api.scheduler;

import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SchedulerFailureTest {
    @Test
    void nonfatalErrorsDoNotCancelUnrelatedTickWork() {
        var scheduler = new Scheduler();
        try {
            var count = new AtomicInteger();
            scheduler.runSyncTask(new SyncTask() {
                @Override public void run() { throw new NoSuchMethodError("plugin API mismatch"); }
            });
            var delayed = scheduler.submitDelayedTask(() -> { throw new AssertionError("plugin assertion"); }, 1);
            var sync = scheduler.submitSyncTask(() -> { throw new Error("plugin error"); });
            scheduler.submitSyncTask(count::incrementAndGet);
            scheduler.tick();
            assertEquals(1, count.get());
            assertThrows(ExecutionException.class, delayed::get);
            assertThrows(ExecutionException.class, sync::get);
        } finally {
            scheduler.shutdown();
        }
    }
}
