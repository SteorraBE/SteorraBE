package com.jaiden.steorra.core.logging;

import java.io.*;
import java.nio.file.*;

public final class ServerLog implements AutoCloseable {
    private final PrintStream stdout = System.out, stderr = System.err;
    private final Path directory;
    private final long limit;
    private final int archives;
    private OutputStream output;
    private long size;

    public ServerLog(Path directory, long limit, int archives) throws IOException {
        this.directory = Files.createDirectories(directory);
        this.limit = limit;
        this.archives = archives;
        open();
        System.setOut(tee(stdout));
        System.setErr(tee(stderr));
    }

    public void display(String line) {
        stdout.println(line);
    }

    public void detail(String message) {
        byte[] bytes = (message + System.lineSeparator()).getBytes(stdout.charset());
        append(bytes, 0, bytes.length);
    }

    private Path path(int index) { return directory.resolve(index == 0 ? "latest.log" : "server-" + index + ".log"); }

    private void open() throws IOException {
        output = Files.newOutputStream(path(0), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        size = Files.size(path(0));
    }

    private PrintStream tee(PrintStream console) {
        return new PrintStream(new OutputStream() {
            @Override public void write(int b) { write(new byte[]{(byte)b}, 0, 1); }
            @Override public void write(byte[] data, int off, int len) {
                console.write(data, off, len);
                append(data, off, len);
            }
            @Override public void flush() { console.flush(); }
        }, true, console.charset());
    }

    private synchronized void append(byte[] data, int off, int len) {
        if (output == null) return;
        try {
            if (size >= limit) {
                output.close();
                for (int i = archives; i > 0; i--)
                    if (Files.exists(path(i - 1))) Files.move(path(i - 1), path(i), StandardCopyOption.REPLACE_EXISTING);
                open();
            }
            output.write(data, off, len);
            size += len;
        } catch (IOException e) {
            stderr.println("File logging disabled: " + e);
            try { output.close(); } catch (IOException ignored) {}
            output = null;
        }
    }

    @Override public synchronized void close() throws IOException {
        System.setOut(stdout);
        System.setErr(stderr);
        if (output != null) output.close();
        output = null;
    }
}
