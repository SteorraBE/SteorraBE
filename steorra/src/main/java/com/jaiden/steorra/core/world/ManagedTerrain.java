package com.jaiden.steorra.core.world;

import com.jaiden.steorra.core.world.generator.OverworldGenerator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;

public record ManagedTerrain(String generator, int surfaceY, Long seed, OverworldGenerator.Version overworldVersion) {
    private static final String LEGACY_VERSION = "steorra-terrain-1";
    private static final String SEEDED_VERSION = "steorra-terrain-2";
    private static final String CAVES_VERSION = "steorra-terrain-3";
    private static final String BIOMES_VERSION = "steorra-terrain-4";
    private static final String LAVA_VERSION = "steorra-terrain-5";
    private static final String NATURAL_VERSION = "steorra-terrain-6";
    private static final String FRONTIER_VERSION = "steorra-terrain-7";
    private static final String LANDSCAPE_VERSION = "steorra-terrain-8";
    private static final String DENSITY_VERSION = "steorra-terrain-9";
    private static final String CLIMATE_VERSION = "steorra-terrain-10";
    private static final String CAVERNS_VERSION = "steorra-terrain-11";
    private static final String DECORATED_VERSION = "steorra-terrain-12";
    private static final String CONTINENTS_VERSION = "steorra-terrain-16";
    private static final String FORESTS_VERSION = "steorra-terrain-15";
    private static final String RIDGES_VERSION = "steorra-terrain-14";
    private static final String STRUCTURES_VERSION = "steorra-terrain-13";
    private static final String FILE_NAME = "terrain-profile.txt";

    public ManagedTerrain {
        switch (generator) {
            case "flat", "survival-flat", "void" -> {
                if (seed != null || overworldVersion != null) {
                    throw new IllegalArgumentException("Unexpected Overworld settings for " + generator);
                }
            }
            case "overworld" -> {
                if (seed == null || overworldVersion == null) {
                    throw new IllegalArgumentException("The Overworld preset requires a seed and a generator version");
                }
                OverworldGenerator.validateSeaLevel(surfaceY);
            }
            default -> throw new IllegalArgumentException("Unknown managed generator " + generator);
        }
    }

    public ManagedTerrain(String generator, int surfaceY) {
        this(generator, surfaceY, null, null);
    }

    public ManagedTerrain(String generator, int surfaceY, Long seed) {
        this(generator, surfaceY, seed, "overworld".equals(generator) ? OverworldGenerator.Version.NATURAL : null);
    }

    public static Optional<ManagedTerrain> loadOrCreate(Path worldDirectory, ManagedTerrain configured) {
        Path file = worldDirectory.resolve(FILE_NAME);
        try {
            if (Files.exists(worldDirectory) && !Files.isDirectory(worldDirectory)) {
                throw new IOException("Expected a world directory");
            }
            if (hasForeignWorldFiles(worldDirectory)) {
                throw new IOException("This folder contains a foreign world format and must be converted before opening in Steorra");
            }
            if (Files.exists(file)) {
                var lines = Files.readAllLines(file);
                if (lines.size() == 3 && lines.getFirst().equals(LEGACY_VERSION)) {
                    return Optional.of(new ManagedTerrain(lines.get(1), Integer.parseInt(lines.get(2))));
                }
                var version = switch (lines.isEmpty() ? "" : lines.getFirst()) {
                    case SEEDED_VERSION -> OverworldGenerator.Version.SURFACE;
                    case CAVES_VERSION -> OverworldGenerator.Version.CAVES;
                    case BIOMES_VERSION -> OverworldGenerator.Version.BIOMES;
                    case LAVA_VERSION -> OverworldGenerator.Version.LAVA_POOLS;
                    case NATURAL_VERSION -> OverworldGenerator.Version.NATURAL;
                    case CONTINENTS_VERSION -> OverworldGenerator.Version.CONTINENTS;
                    case FORESTS_VERSION -> OverworldGenerator.Version.FORESTS;
                    case RIDGES_VERSION -> OverworldGenerator.Version.RIDGES;
                    case STRUCTURES_VERSION -> OverworldGenerator.Version.STRUCTURES;
                    case DECORATED_VERSION -> OverworldGenerator.Version.DECORATED;
                    case CAVERNS_VERSION -> OverworldGenerator.Version.CAVERNS;
                    case CLIMATE_VERSION -> OverworldGenerator.Version.CLIMATE;
                    case DENSITY_VERSION -> OverworldGenerator.Version.DENSITY;
                    case LANDSCAPE_VERSION -> OverworldGenerator.Version.LANDSCAPE;
                    case FRONTIER_VERSION -> OverworldGenerator.Version.FRONTIER;
                    default -> null;
                };
                if (lines.size() == 4 && version != null) {
                    return Optional.of(new ManagedTerrain(lines.get(1), Integer.parseInt(lines.get(2)),
                            Long.parseLong(lines.get(3)), version));
                }
                throw new IOException("Invalid terrain profile");
            }
            if (!Files.notExists(worldDirectory)) return Optional.empty();
            Files.createDirectories(worldDirectory.toAbsolutePath().getParent());
            Files.createDirectory(worldDirectory);
            String version = switch (configured.overworldVersion) {
                case null -> LEGACY_VERSION;
                case SURFACE -> SEEDED_VERSION;
                case CAVES -> CAVES_VERSION;
                case BIOMES -> BIOMES_VERSION;
                case LAVA_POOLS -> LAVA_VERSION;
                case NATURAL -> NATURAL_VERSION;
                case CONTINENTS -> CONTINENTS_VERSION;
                case FORESTS -> FORESTS_VERSION;
                case RIDGES -> RIDGES_VERSION;
                case STRUCTURES -> STRUCTURES_VERSION;
                case DECORATED -> DECORATED_VERSION;
                case CAVERNS -> CAVERNS_VERSION;
                case CLIMATE -> CLIMATE_VERSION;
                case DENSITY -> DENSITY_VERSION;
                case LANDSCAPE -> LANDSCAPE_VERSION;
                case FRONTIER -> FRONTIER_VERSION;
            };
            String seedLine = configured.seed == null ? "" : configured.seed + "\n";
            Files.writeString(file, version + "\n" + configured.generator + "\n" + configured.surfaceY + "\n" + seedLine,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return Optional.of(configured);
        } catch (IOException | IllegalArgumentException exception) {
            throw new ChunkStorageException("Could not open world " + worldDirectory + ": " + exception.getMessage(), exception);
        }
    }

    private static boolean hasForeignWorldFiles(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) return false;
        if (Files.exists(directory.resolve("dimension-profile.txt")) || Files.exists(directory.resolve("level.dat")) || Files.isDirectory(directory.resolve("db"))
                || Files.isDirectory(directory.resolve("region"))) return true;
        try (var files = Files.newDirectoryStream(directory, path -> {
            String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            return Files.isRegularFile(path) && (name.endsWith(".polar") || name.endsWith(".mcworld"));
        })) {
            return files.iterator().hasNext();
        }
    }
}
