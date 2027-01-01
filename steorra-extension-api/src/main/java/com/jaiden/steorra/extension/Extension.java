package com.jaiden.steorra.extension;

@FunctionalInterface
public interface Extension {
    Activation define(Contributions contributions);

    @FunctionalInterface
    interface Activation {
        void connect(Services services) throws Exception;
    }
}
