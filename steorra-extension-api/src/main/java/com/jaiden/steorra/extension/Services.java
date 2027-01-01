package com.jaiden.steorra.extension;

import java.util.Optional;

public interface Services {
    <T> T use(Class<T> domain);
    <T> Optional<T> from(String dependency, Class<T> contract);
    void own(AutoCloseable resource);
}
