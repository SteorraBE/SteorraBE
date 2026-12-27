package com.jaiden.steorra.api.service;

import java.util.HashMap;
import java.util.Map;

public class ServiceManager {
    private static final Map<Class<?>, Service> services = new HashMap<>();

    public static <T extends Service> void register(Class<T> cls, T service) {
        services.put(cls, service);
    }

    public static <T extends Service> T get(Class<T> cls) {
        return cls.cast(services.get(cls));
    }
}
