package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;

import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static com.jaiden.steorra.api.world.VanillaBiomeIds.*;

final class Structures {
    private final OverworldGenerator.Version version;

    Structures(OverworldGenerator.Version version) {
        this.version = version;
    }

    static final int GRID = 192;

    enum Kind {
        VILLAGE(-12, 1, -11), TEMPLE(3, -4, -3), SHIPWRECK(0, 2, -5),
        MINESHAFT(7, 1, 9), STRONGHOLD(-14, 1, 2), ANCIENT_CITY(13, 1, 12);

        final int dx, dy, dz;

        Kind(int dx, int dy, int dz) {
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
        }
    }

    record Site(Kind kind, int x, int y, int z) {
        BlockPosition chest() {
            return new BlockPosition(x + kind.dx, y + kind.dy, z + kind.dz);
        }

        boolean intersects(Chunk chunk) {
            int left = chunk.x() * 16, north = chunk.z() * 16;
            return x + 28 >= left && x - 28 < left + 16 && z + 28 >= north && z - 28 < north + 16;
        }
    }

    private record Region(WorldSettings settings, int sea, int x, int z, Site surface, Site below) {}

    private final AtomicReferenceArray<Region> regions = new AtomicReferenceArray<>(64);

    private Region region(WorldSettings settings, int sea, int x, int z) {
        int index = (x * 31 + z) & (regions.length() - 1);
        var region = regions.get(index);
        if (region == null || region.x != x || region.z != z || region.sea != sea || !region.settings.equals(settings)) {
            region = new Region(settings, sea, x, z, locate(settings, sea, x, z, false, version),
                    locate(settings, sea, x, z, true, version));
            regions.set(index, region);
        }
        return region;
    }

    void generate(GenerationContext context, Chunk chunk, int sea, int[][] heights) {
        int gx = Math.floorDiv(chunk.x(), GRID / 16), gz = Math.floorDiv(chunk.z(), GRID / 16);
        var plan = region(context.settings(), sea, gx, gz);
        if (plan.surface != null && plan.surface.intersects(chunk))
            new StructureBuilder(context, chunk, plan.surface, heights).build();
        if (plan.below != null && plan.below.intersects(chunk))
            new StructureBuilder(context, chunk, plan.below, heights).build();
    }

    String chest(WorldSettings settings, int sea, BlockPosition pos) {
        var plan = region(settings, sea, Math.floorDiv(pos.x(), GRID), Math.floorDiv(pos.z(), GRID));
        var site = pos.y() < sea - 16 ? plan.below : plan.surface;
        return site != null && site.chest().equals(pos) ? site.kind.name() : null;
    }

    static Site locate(WorldSettings settings, int sea, int gx, int gz, boolean underground) {
        return locate(settings, sea, gx, gz, underground, OverworldGenerator.Version.STRUCTURES);
    }

    private static Site locate(WorldSettings settings, int sea, int gx, int gz, boolean underground,
                               OverworldGenerator.Version version) {
        long seed = settings.seed();
        var random = new SplittableRandom(OverworldGenerator.coordinateSeed(
                seed ^ (underground ? 0xAA32897L : 0xFA73C9L), gx, gz));
        int x = gx * GRID + random.nextInt(32, GRID - 32);
        int z = gz * GRID + random.nextInt(32, GRID - 32);
        if (underground) {
            int roll = random.nextInt(48);
            if (roll >= 18) return null;
            Kind kind = roll == 0 ? Kind.STRONGHOLD : roll <= 2 ? Kind.ANCIENT_CITY : Kind.MINESHAFT;
            int y = switch (kind) {
                case STRONGHOLD -> sea - 86;
                case ANCIENT_CITY -> sea - 110;
                default -> sea - random.nextInt(61, 83);
            };
            if (y < settings.minY() + 6 || y + 16 >= settings.minY() + settings.height()) return null;
            if (kind == Kind.ANCIENT_CITY && sample(seed, x, z, sea, version).height() < sea + 12) return null;
            return new Site(kind, x, y, z);
        }
        if (Math.abs(x - settings.spawn().x()) <= 34 && Math.abs(z - settings.spawn().z()) <= 34) return null;
        var center = sample(seed, x, z, sea, version);
        int y = center.height();
        Kind kind = switch (center.biome()) {
            case DESERT -> Kind.TEMPLE;
            case PLAINS, MEADOW, SAVANNA, SAVANNA_PLATEAU, TAIGA, COLD_TAIGA, ICE_PLAINS -> Kind.VILLAGE;
            case OCEAN, DEEP_OCEAN, WARM_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN,
                    COLD_OCEAN, DEEP_COLD_OCEAN -> Kind.SHIPWRECK;
            default -> null;
        };
        if (kind == null || y < settings.minY() + 10 || y + 20 >= settings.minY() + settings.height()) return null;
        boolean wreck = kind == Kind.SHIPWRECK;
        if (wreck ? y > sea - 7 || y < sea - 17 : y < sea + 3) return null;
        int radius = kind == Kind.VILLAGE ? 16 : 10;
        for (int dx = -radius; dx <= radius; dx += 2) for (int dz = -radius; dz <= radius; dz += 2) {
            var column = sample(seed, x + dx, z + dz, sea, version);
            if (Math.abs(column.height() - y) > (wreck ? 4 : 3) || column.gaps() != 0) return null;
            if (!wreck && (column.height() <= sea || Caverns.openingDepth(seed, x + dx, z + dz, sea, column.height()) > 0))
                return null;
        }
        return new Site(kind, x, y, z);
    }

    private static Landscape sample(long seed, int x, int z, int sea, OverworldGenerator.Version version) {
        return Landscape.sample(seed, x, z, sea, Chunk.OVERWORLD_MIN_Y,
                Chunk.OVERWORLD_MIN_Y + Chunk.OVERWORLD_HEIGHT - 1, version);
    }
}
