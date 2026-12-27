package com.jaiden.steorra.api.plugin;

import com.jaiden.steorra.api.scheduler.Scheduler;

public abstract class Plugin {
    private final String name;
    private Scheduler scheduler;
    private PluginContext context;

    public Plugin(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void init(Scheduler scheduler) {
        this.scheduler = scheduler;
    }

    public Scheduler getScheduler() {
        return scheduler;
    }

    final void bindContext(PluginContext context) {
        this.context = context;
    }

    public final PluginContext getContext() {
        if (context == null) throw new IllegalStateException("Plugin context is not initialized");
        return context;
    }

    public void onLoad() {}

    public abstract void onEnable();

    public void onTick() {}

    public void onDisable() {}
}
