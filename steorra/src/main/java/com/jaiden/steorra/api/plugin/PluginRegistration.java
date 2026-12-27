package com.jaiden.steorra.api.plugin;

@FunctionalInterface
public interface PluginRegistration extends AutoCloseable {
    @Override
    void close();
}
