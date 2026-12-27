package com.jaiden.steorra.api.plugin;

import java.util.Set;

public final class PluginApi {
    public static final String VERSION = "1.2";
    public static final Set<String> SUPPORTED = Set.of("1.0", "1.1", VERSION);
    private PluginApi() {}
}
