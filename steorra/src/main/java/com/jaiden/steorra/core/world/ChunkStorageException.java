package com.jaiden.steorra.core.world;

public final class ChunkStorageException extends RuntimeException {
    @java.io.Serial
    private static final long serialVersionUID = 1L;

    public ChunkStorageException(String message) {
        super(message);
    }

    public ChunkStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
