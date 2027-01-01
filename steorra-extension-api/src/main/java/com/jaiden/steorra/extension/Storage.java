package com.jaiden.steorra.extension;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

public interface Storage {
    Path directory();
    Optional<String> get(String key);
    Map<String, String> snapshot();
    void put(String key, String value);
    void remove(String key);
    void flush();
}
