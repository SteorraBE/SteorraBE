package com.jaiden.steorra.extension;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

public interface Tasks {
    Future<?> next(Runnable task);
    Future<?> after(long ticks, Runnable task);
    Future<?> repeatAsync(long ticks, Runnable task);
    <T> CompletableFuture<T> async(Callable<T> task);
    AutoCloseable eachTick(Runnable task);
    int pending();
}
