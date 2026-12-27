package com.jaiden.steorra.api.event;

public final class PluginLifecycleEvent extends Event {
    public enum Stage { ENABLED, DISABLING, FAILED }
    private final String name;
    private final Stage stage;

    public PluginLifecycleEvent(String name, Stage stage) {
        this.name = name;
        this.stage = stage;
    }

    public String name() { return name; }
    public Stage stage() { return stage; }
}
