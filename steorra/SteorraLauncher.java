import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import static java.nio.file.StandardCopyOption.*;

public class SteorraLauncher {
    private static final Path STATE = Path.of(".steorra-launcher");
    private static final Path PREVIOUS = STATE.resolve("previous.jar");
    private static final Pattern NAME = Pattern.compile("steorra-([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:-(dev|alpha|beta|rc|phase)\\.?([0-9]+))?\\.jar");
    private static final int TIMEOUT = Integer.getInteger("steorra.startupSeconds", 180);

    public static void main(String[] args) throws Exception {
        if (TIMEOUT <= 0) throw new IllegalArgumentException("Startup timeout must be positive");
        if (args.length > 1 || args.length == 1 && !args[0].equals("--rollback"))
            throw new IllegalArgumentException("Usage: start.bat [--rollback]");
        Files.createDirectories(STATE);
        try (var channel = FileChannel.open(STATE.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) throw new IOException("A launcher is already running in this directory.");
            var active = locate();
            int code;
            boolean rollback = args.length == 1;
            do {
                code = launch(active, rollback);
                rollback = false;
            } while (code == 42);
            if (code != 0) System.exit(code);
        }
    }

    private static Path locate() throws IOException {
        Path installed = Path.of("Steorra.jar");
        if (Files.isRegularFile(installed) || Files.isRegularFile(staged(installed))) return installed;
        Path pom = Path.of("pom.xml");
        if (Files.isRegularFile(pom)) {
            var match = Pattern.compile("<artifactId>steorra</artifactId>\\s*<version>([^<]+)</version>")
                    .matcher(Files.readString(pom));
            if (!match.find()) throw new IOException("Cannot determine the Maven server version.");
            String version = match.group(1);
            Path marker = Path.of("target", "steorra-version.txt");
            if (version.matches(".+-dev[.][0-9]+") && Files.isRegularFile(marker)) {
                String built = Files.readString(marker).strip();
                String prefix = version.substring(0, version.lastIndexOf('.') + 1);
                if (!built.matches(Pattern.quote(prefix) + "[1-9][0-9]*")
                        || Long.parseLong(built.substring(prefix.length())) < Long.parseLong(version.substring(prefix.length())))
                    throw new IOException("Build does not match " + version + ". Run Maven package again.");
                version = built;
            }
            String name = "steorra-" + version + ".jar";
            if (!NAME.matcher(name).matches()) throw new IOException("Invalid server version in pom.xml");
            Path exact = Path.of("target", name);
            if (Files.isRegularFile(exact) || Files.isRegularFile(staged(exact))) return exact;
            throw new IOException("Missing " + exact + ". Run ..\\mvnw.cmd package from this folder or install Steorra.jar.");
        }
        List<Path> candidates = new ArrayList<>();
        for (Path dir : List.of(Path.of("target"), Path.of("."))) {
            if (!Files.isDirectory(dir)) continue;
            try (var files = Files.list(dir)) {
                files.filter(Files::isRegularFile).filter(p -> NAME.matcher(p.getFileName().toString()).matches())
                    .forEach(candidates::add);
            }
        }
        if (candidates.isEmpty()) throw new IOException("Place Steorra.jar beside start.bat.");
        if (candidates.size() != 1) throw new IOException("Rename the desired JAR to Steorra.jar. Multiple alternatives found: " + candidates);
        return candidates.getFirst();
    }

    private static Path staged(Path jar) {
        return jar.resolveSibling(jar.getFileName() + ".next");
    }

    private static void replace(Path source, Path destination) throws IOException {
        Path parent = destination.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path tmp = Files.createTempFile(parent, "steorra-", ".tmp");
        try {
            Files.copy(source, tmp, REPLACE_EXISTING);
            Files.move(tmp, destination, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void verify(Path path) throws IOException {
        try (var jar = new JarFile(path.toFile())) {
            if (jar.getManifest() == null || jar.getManifest().getMainAttributes().getValue("Main-Class") == null
                    || jar.getEntry("com/jaiden/steorra/core/Server.class") == null
                    || jar.getEntry("io/netty/util/concurrent/DefaultPromise.class") == null)
                throw new IOException("Expected a runnable, shaded Steorra server JAR.");
        }
    }

    private static int launch(Path active, boolean rollback) throws Exception {
        Path next = staged(active);
        if (rollback && Files.exists(next)) throw new IOException("Remove the staged .next before manual rollback.");
        Path source = rollback ? PREVIOUS : Files.exists(next) ? next : active;
        Path runtime = Files.createTempFile(STATE, "runtime-", ".jar");
        try {
            if (source.equals(active)) return run(active, runtime, () -> {});
            if (Files.exists(active)) verify(active);
            boolean[] ready = {false};
            try {
                return run(source, runtime, () -> {
                    ready[0] = true;
                    if (Files.mismatch(runtime, source) != -1) throw new IOException("Update changed during startup.");
                    if (Files.exists(active) && !rollback) replace(active, PREVIOUS);
                    replace(runtime, active);
                    if (rollback) Files.delete(PREVIOUS);
                    else Files.delete(next);
                    System.out.println("[Launcher] Installed " + source + " after successful startup.");
                });
            } catch (IOException failure) {
                if (ready[0] || rollback) throw failure;
                System.err.println("[Launcher] Update failed: " + failure.getMessage());
                if (Files.exists(next) && Files.mismatch(runtime, next) == -1)
                    Files.move(next, STATE.resolve("failed-" + UUID.randomUUID() + ".jar"));
                if (!Files.exists(active)) throw failure;
                System.err.println("[Launcher] Rolling back to " + active);
                return run(active, runtime, () -> {});
            }
        } finally {
            Files.deleteIfExists(runtime);
        }
    }

    @FunctionalInterface
    interface Ready { void install() throws IOException; }

    private static int run(Path source, Path runtime, Ready onReady) throws Exception {
        Files.copy(source, runtime, REPLACE_EXISTING);
        verify(runtime);
        boolean terminal = System.console() != null && (System.getenv("WT_SESSION") != null
                || System.getenv("ANSICON") != null || System.getenv("TERM") != null
                || !System.getProperty("os.name").startsWith("Windows"));
        Process child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dsteorra.launcher=true", "-Dsteorra.terminal=" + terminal, "-jar", runtime.toString())
                .redirectInput(ProcessBuilder.Redirect.INHERIT).redirectErrorStream(true).start();
        var watchdog = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(TimeUnit.SECONDS.toMillis(TIMEOUT));
                System.err.println("[Launcher] Startup timed out.");
                child.destroy();
                if (!child.waitFor(10, TimeUnit.SECONDS)) child.destroyForcibly();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        boolean ready = false;
        try (var out = child.inputReader()) {
            String line;
            while ((line = out.readLine()) != null) {
                if (!ready && line.equals("[INFO] Steorra Server started!")) {
                    watchdog.interrupt();
                    watchdog.join();
                    ready = true;
                    onReady.install();
                } else System.out.println(line);
            }
            int code = child.waitFor();
            if (!ready) throw new IOException("Server exited before ready (exit " + code + ").");
            return code;
        } finally {
            watchdog.interrupt();
            if (child.isAlive()) {
                child.destroy();
                if (!child.waitFor(10, TimeUnit.SECONDS)) child.destroyForcibly().waitFor();
            }
        }
    }
}
