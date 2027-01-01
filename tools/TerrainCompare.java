import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.chunk.SubChunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.world.DiskWorldProvider;
import com.jaiden.steorra.core.world.LegacyBlockIds;
import com.jaiden.steorra.core.world.generator.OverworldGenerator;
import java.nio.file.Path;

/** Read a converted reference world without generating any missing reference chunks. */
public final class TerrainCompare {
    public static void main(String[] args) throws Exception {
        if (args.length != 6)
            throw new IllegalArgumentException("Expected directory seed minChunkX minChunkZ width depth");
        long seed = Long.parseLong(args[1]);
        int x0 = Integer.parseInt(args[2]), z0 = Integer.parseInt(args[3]);
        int width = Integer.parseInt(args[4]), depth = Integer.parseInt(args[5]);
        if (width <= 0 || depth <= 0) throw new IllegalArgumentException("Empty comparison area");
        int x1 = Math.addExact(x0, width), z1 = Math.addExact(z0, depth);
        var registry = BedrockVanillaBlockData.load().blockStates();
        int air = registry.stateId(registry.type("minecraft:air").defaultState());
        var generator = new OverworldGenerator(63, OverworldGenerator.Version.CONTINENTS);
        var settings = WorldSettings.overworld("comparison", seed, 1, generator.spawnNear(seed, 0, 0));
        var context = new GenerationContext(settings, registry);
        int missing = 0;
        long states = 0, biomes = 0, cells = 0, columns = 0, topDelta = 0;
        try (var source = new DiskWorldProvider(Path.of(args[0]), registry, new LegacyBlockIds(registry))) {
            System.out.println("chunkX,chunkZ,blockMismatches,biomeMismatches,absoluteTopErrorSum");
            for (int cx = x0; cx < x1; cx++) for (int cz = z0; cz < z1; cz++) {
                Chunk expected = source.loadChunk(cx, cz).orElse(null);
                if (expected == null) {
                    missing++;
                    System.err.println("Missing reference chunk " + cx + "," + cz);
                    continue;
                }
                var actual = Chunk.overworld(cx, cz, air, 1);
                generator.generate(context, actual);
                if (actual.minY() != expected.minY() || actual.height() != expected.height())
                    throw new IllegalArgumentException("Expected full Overworld height");
                int blocks = 0, climate = 0, delta = 0;
                for (int section = 0; section < actual.sectionCount(); section++) {
                    var a = actual.subChunkByIndex(section);
                    var b = expected.subChunkByIndex(section);
                    for (int i = 0; i < SubChunk.BLOCK_COUNT; i++) {
                        if (a.biomes().get(i) != b.biomes().get(i)) climate++;
                        if (different(a, b, i, air)) blocks++;
                        cells++;
                    }
                }
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    delta += Math.abs(top(actual, x, z) - top(expected, x, z));
                    columns++;
                }
                states += blocks;
                biomes += climate;
                topDelta += delta;
                System.out.printf("%d,%d,%d,%d,%d%n", cx, cz, blocks, climate, delta);
            }
        }
        if (cells == 0) throw new IllegalArgumentException("No saved reference chunks in this area");
        System.err.printf(java.util.Locale.ROOT,
                "%d cells, %d differing blocks, %d differing biomes, mean absolute top error %.3f blocks, %d missing chunks%n",
                cells, states, biomes, (double) topDelta / columns, missing);
        if (missing != 0 || states != 0 || biomes != 0) System.exit(1);
    }

    private static boolean different(SubChunk a, SubChunk b, int i, int air) {
        for (int layer = 0; layer < Math.max(a.blockLayerCount(), b.blockLayerCount()); layer++) {
            int left = layer < a.blockLayerCount() ? a.blockLayer(layer).get(i) : air;
            int right = layer < b.blockLayerCount() ? b.blockLayer(layer).get(i) : air;
            if (left != right) return true;
        }
        return false;
    }

    private static int top(Chunk chunk, int x, int z) {
        int y = chunk.maxY();
        while (y >= chunk.minY() && chunk.blockStateId(x, y, z) == chunk.airStateId()) y--;
        return y;
    }
}
