package com.jaiden.steorra.build;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

public final class NumberBuild implements Runnable {
    private final Properties properties;

    public NumberBuild(Properties projectProperties) {
        properties = projectProperties;
    }

    @Override
    public void run() {
        String version = properties.getProperty("steorra.sourceVersion");
        String build = properties.getProperty("steorra.build");
        if ("local".equals(build) && version.matches(".+-dev[.][0-9]+")) {
            int suffix = version.lastIndexOf("-dev.");
            String target = version.substring(0, suffix);
            long minimum = Long.parseLong(version.substring(suffix + 5));
            try {
                long number = next(Path.of(properties.getProperty("steorra.directory"), ".local-builds"), target, minimum);
                version = target + "-dev." + number;
                build = "local." + number;
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot reserve a local Steorra build number", e);
            }
        }
        properties.setProperty("steorra.outputVersion", version);
        properties.setProperty("steorra.outputBuild", build);
        System.out.println("Steorra build " + version + " (" + build + ")");
    }

    public static final class Completed {
        private Completed() {}

        public static void main(String[] args) throws IOException {
            Path target = Path.of(args[0]);
            String version = args[1];
            for (String suffix : new String[]{".jar", "-plugin-api.jar"}) {
                Path jar = target.resolve("steorra-" + version + suffix);
                if (!Files.isRegularFile(jar)) throw new IOException("Missing artifact " + jar);
            }
            Path tmp = target.resolve("steorra-version.tmp");
            Files.writeString(tmp, version);
            Files.move(tmp, target.resolve("steorra-version.txt"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static long next(Path directory, String target, long minimum) throws IOException {
        if (!target.matches("[0-9]+[.][0-9]+[.][0-9]+")) throw new IOException("Invalid target " + target);
        Files.createDirectories(directory);
        Path counter = directory.resolve(target + ".txt");
        try (var file = FileChannel.open(directory.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = file.lock()) {
            if (!lock.isValid()) throw new IOException("Cannot lock local counter");
            long previous = Files.exists(counter) ? Long.parseLong(Files.readString(counter).strip()) : 0;
            if (previous < 0) throw new IOException("Invalid build number in " + counter);
            long number = Math.max(minimum, Math.incrementExact(previous));
            Path tmp = directory.resolve(target + ".tmp");
            Files.writeString(tmp, Long.toString(number));
            Files.move(tmp, counter, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return number;
        }
    }
}
