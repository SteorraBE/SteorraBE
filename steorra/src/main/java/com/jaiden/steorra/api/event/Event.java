package com.jaiden.steorra.api.event;

public abstract class Event {
    private boolean cancelled = false;

    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean cancel) { this.cancelled = cancel; }
}
