package com.jaiden.steorra.api.scheduler;

public abstract class Task {
    private boolean cancelled = false;

    public boolean isCancelled() { return cancelled; }
    public void cancel() { cancelled = true; }

    public abstract void run();
}
