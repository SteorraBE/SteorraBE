package com.jaiden.steorra.core.config;

import java.util.Map;
import java.util.Set;

public record AdminConfig(int backupMinutes, int keep, int logMiB, int archives, int watchdogSeconds,
                          boolean migratePlayers) {
    public static AdminConfig read(Object value) {
        if (!(value instanceof Map<?,?> map)) throw new IllegalArgumentException("administration must be a mapping");
        var keys = Set.of("backup-minutes", "backup-keep", "log-size-mib", "log-archives",
                "watchdog-seconds", "migrate-players");
        for (Object key : map.keySet())
            if (!(key instanceof String) || !keys.contains(key))
                throw new IllegalArgumentException("Unknown administration setting " + key);
        if (map.containsKey("migrate-players") && !(map.get("migrate-players") instanceof Boolean))
            throw new IllegalArgumentException("migrate-players must be true or false");
        int timeout = number(map, "watchdog-seconds", 60, 0, 3600);
        if (timeout > 0 && timeout < 5) throw new IllegalArgumentException("Use 0 or at least 5 watchdog seconds");
        return new AdminConfig(number(map, "backup-minutes", 60, 0, 10080),
                number(map, "backup-keep", 5, 1, 100), number(map, "log-size-mib", 16, 1, 1024),
                number(map, "log-archives", 5, 1, 100), timeout, Boolean.TRUE.equals(map.get("migrate-players")));
    }

    private static int number(Map<?,?> map, String key, int fallback, int min, int max) {
        if (!map.containsKey(key)) return fallback;
        if (map.get(key) instanceof Integer n && n >= min && n <= max) return n;
        throw new IllegalArgumentException(key + " must be an integer from " + min + " to " + max);
    }
}
