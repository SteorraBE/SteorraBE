package com.jaiden.steorra.core;

public final class CallbackFailure {
    private CallbackFailure() {}

    @SuppressWarnings("removal")
    public static void report(String context, Throwable failure) {
        if (failure instanceof VirtualMachineError fatal) throw fatal;
        if (failure instanceof ThreadDeath death) throw death;
        System.err.println(context);
        failure.printStackTrace(System.err);
    }
}
