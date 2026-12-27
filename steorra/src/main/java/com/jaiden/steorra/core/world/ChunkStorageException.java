package com.jaiden.steorra.core.world;

public final class ChunkStorageException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ChunkStorageException(String message) {
        super(message);
    }

    public ChunkStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
