package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.chunk.Chunk;

import java.util.PriorityQueue;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class WorldLight {
    private static final int MAX_LIGHT = 15;
    private static final int HOSTILE_LIGHT_LIMIT = 7;
    private static final Pattern NUMBERED_LIGHT = Pattern.compile("minecraft:light_block_([0-9]{1,2})");
    private static final int[][] DIRECTIONS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private WorldLight() {}

    public static Light sample(World world, int x, int y, int z) {
        return sample(world, new BlockPosition(x, y, z), MAX_LIGHT);
    }

    static boolean isDark(World world, int x, int y, int z) {
        return sample(world, new BlockPosition(x, y, z), HOSTILE_LIGHT_LIMIT + 1).brightness()
                <= HOSTILE_LIGHT_LIMIT;
    }

    private static Light sample(World world, BlockPosition origin, int enoughLight) {
        var lookup = new Lookup(world);
        var first = lookup.block(origin);
        if (first == null) return new Light(lookup.daylight, 0);
        int emitted = emission(first);
        if (opacity(first) == MAX_LIGHT) return new Light(0, emitted);
        int sky = lookup.sky(origin);
        int block = emitted;
        if (Math.max(sky, block) >= enoughLight && enoughLight < MAX_LIGHT) return new Light(sky, block);

        var best = new HashMap<BlockPosition, Integer>();
        var frontier = new PriorityQueue<>(Comparator.comparingInt(Step::distance));
        best.put(origin, 0);
        frontier.add(new Step(origin, 0, Math.max(1, opacity(first))));
        int maximumDistance = MAX_LIGHT - (enoughLight == MAX_LIGHT ? 1 : enoughLight);
        while (!frontier.isEmpty()) {
            Step step = frontier.remove();
            if (step.distance() >= maximumDistance) break;
            if (step.distance() > best.get(step.pos())) continue;
            int distance = step.distance() + step.loss();
            if (distance > maximumDistance || MAX_LIGHT - distance <= block && lookup.daylight - distance <= sky)
                continue;
            for (int[] direction : DIRECTIONS) {
                var pos = new BlockPosition(step.pos().x() + direction[0],
                        step.pos().y() + direction[1], step.pos().z() + direction[2]);
                if (best.getOrDefault(pos, MAX_LIGHT) <= distance) continue;
                best.put(pos, distance);
                var state = lookup.block(pos);
                if (state == null) continue;
                block = Math.max(block, emission(state) - distance);
                int loss = opacity(state);
                if (loss < MAX_LIGHT) {
                    if (lookup.daylight - distance > sky) sky = Math.max(sky, lookup.sky(pos) - distance);
                    if (distance < maximumDistance) frontier.add(new Step(pos, distance, Math.max(1, loss)));
                }
                if (enoughLight < MAX_LIGHT && Math.max(sky, block) >= enoughLight) return new Light(sky, block);
            }
        }
        return new Light(sky, block);
    }

    private static int opacity(BlockState state) {
        String id = state.identifier();
        if (id.equals("minecraft:tinted_glass")) return MAX_LIGHT;
        if (id.endsWith("_wall") || id.endsWith("_bars") || id.endsWith("_chain")
                || id.endsWith("copper_grate") || id.equals("minecraft:mangrove_roots")) return 0;
        if (id.endsWith("_door") || id.endsWith("trapdoor")) {
            return Boolean.TRUE.equals(state.properties().get("open_bit")) ? 0 : MAX_LIGHT;
        }
        if (id.endsWith("fence_gate") || id.endsWith("_sign") || id.contains("glass") || id.endsWith("_torch") || id.endsWith(":torch") || id.endsWith("_lantern")
                || id.endsWith(":lantern") || id.endsWith("_fence") || id.endsWith("_stairs")
                || id.endsWith("_slab") && !id.contains("double")
                || id.contains("light_block") || id.endsWith("_campfire")) return 0;
        if (id.endsWith("candle") || id.endsWith("candle_cake") || id.endsWith(":sea_pickle")
                || id.endsWith(":glow_lichen") || id.endsWith(":end_rod") || id.endsWith(":amethyst_cluster")
                || id.endsWith("_amethyst_bud") || id.endsWith(":vine") || id.endsWith("_sapling")) return 0;
        if (id.endsWith("_leaves")) return 1;
        return switch (id) {
            case "minecraft:portal", "minecraft:end_portal", "minecraft:chorus_flower", "minecraft:air", "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroot", "minecraft:fire", "minecraft:soul_fire",
                 "minecraft:campfire", "minecraft:short_grass", "minecraft:tall_grass",
                 "minecraft:dandelion", "minecraft:poppy", "minecraft:deadbush",
                 "minecraft:snow_layer", "minecraft:ladder", "minecraft:chain", "minecraft:iron_bars" -> 0;
            case "minecraft:water", "minecraft:flowing_water", "minecraft:bubble_column", "minecraft:ice" -> 2;
            default -> MAX_LIGHT;
        };
    }

    private static int emission(BlockState state) {
        String id = state.identifier();
        if ("minecraft:light_block".equals(id)) {
            Object level = state.properties().get("block_light_level");
            return level instanceof Number value ? Math.clamp(value.intValue(), 0, MAX_LIGHT) : 0;
        }
        if (id.startsWith("minecraft:light_block_")) {
            var match = NUMBERED_LIGHT.matcher(id);
            return match.matches() ? Math.min(MAX_LIGHT, Integer.parseInt(match.group(1))) : 0;
        }
        if (id.endsWith("_froglight")) return 15;
        if (id.endsWith("candle") || id.endsWith("candle_cake"))
            return Boolean.TRUE.equals(state.properties().get("lit")) ? 3 * (1 + level(state, "candles")) : 0;
        return switch (id) {
            case "minecraft:lava", "minecraft:flowing_lava", "minecraft:glowstone", "minecraft:sea_lantern",
                 "minecraft:shroomlight", "minecraft:lantern", "minecraft:lit_redstone_lamp",
                 "minecraft:lit_pumpkin", "minecraft:fire" -> 15;
            case "minecraft:torch", "minecraft:end_rod" -> 14;
            case "minecraft:lit_furnace", "minecraft:lit_blast_furnace", "minecraft:lit_smoker" -> 13;
            case "minecraft:portal" -> 11;
            case "minecraft:end_portal", "minecraft:beacon" -> 15;
            case "minecraft:campfire" -> Boolean.TRUE.equals(state.properties().get("extinguished")) ? 0 : 15;
            case "minecraft:soul_campfire" -> Boolean.TRUE.equals(state.properties().get("extinguished")) ? 0 : 10;
            case "minecraft:soul_torch", "minecraft:soul_lantern", "minecraft:soul_fire" -> 10;
            case "minecraft:respawn_anchor" -> switch (level(state, "respawn_anchor_charge")) {
                case 1 -> 3;
                case 2 -> 7;
                case 3 -> 11;
                case 4 -> 15;
                default -> 0;
            };
            case "minecraft:sea_pickle" -> Boolean.TRUE.equals(state.properties().get("dead_bit"))
                    ? 0 : 6 + 3 * level(state, "cluster_count");
            case "minecraft:lit_redstone_ore", "minecraft:lit_deepslate_redstone_ore" -> 9;
            case "minecraft:amethyst_cluster" -> 5;
            case "minecraft:large_amethyst_bud" -> 4;
            case "minecraft:medium_amethyst_bud" -> 2;
            case "minecraft:small_amethyst_bud", "minecraft:dragon_egg" -> 1;
            case "minecraft:redstone_torch" -> 7;
            case "minecraft:magma", "minecraft:glow_lichen" -> 3;
            default -> 0;
        };
    }

    private static int level(BlockState state, String key) {
        return state.properties().get(key) instanceof Number value ? value.intValue() : 0;
    }

    public record Light(int sky, int block) {
        public int brightness() { return Math.max(sky, block); }
    }

    private record Step(BlockPosition pos, int distance, int loss) {}
    private record Column(int x, int z) {}
    private record Filter(int y, int opacity) {}
    private record SkyColumn(int opaqueY, List<Filter> filters) {}

    private static final class Lookup {
        private final World world;
        private final int daylight;
        private final Map<Column, Chunk> chunks = new HashMap<>();
        private final Map<Column, SkyColumn> columns = new HashMap<>();
        private final int minY;
        private final int maxY;

        Lookup(World world) {
            this.world = world;
            this.minY = world.settings().minY();
            this.maxY = world.settings().maxY();
            double sun = Math.cos((world.dayTime() - 6000) * (2 * Math.PI / World.TICKS_PER_DAY));
            int attenuation = switch (world.weather()) {
                case CLEAR -> 0;
                case RAIN -> 3;
                case THUNDER -> 7;
            };
            daylight = world.settings().dimensionId() == 0
                    ? 4 + (int) Math.round((11 - attenuation) * Math.clamp(sun * 3 + 0.5, 0, 1)) : 0;
        }

        private Chunk chunk(int x, int z) {
            var coordinates = new Column(Math.floorDiv(x, 16), Math.floorDiv(z, 16));
            if (!chunks.containsKey(coordinates)) {
                chunks.put(coordinates, world.loadedChunk(coordinates.x(), coordinates.z()).orElse(null));
            }
            return chunks.get(coordinates);
        }

        BlockState block(BlockPosition pos) {
            if (pos.y() < minY || pos.y() > maxY) return null;
            var chunk = chunk(pos.x(), pos.z());
            return chunk == null ? null : chunk.blockState(pos.x() & 15, pos.y(), pos.z() & 15, world.blockStates());
        }

        int sky(BlockPosition pos) {
            if (daylight == 0) return 0;
            var column = columns.computeIfAbsent(new Column(pos.x(), pos.z()), this::scanSky);
            if (pos.y() <= column.opaqueY()) return 0;
            int level = daylight;
            for (Filter filter : column.filters()) {
                if (filter.y() < pos.y()) break;
                level -= filter.opacity();
            }
            return Math.max(0, level);
        }

        private SkyColumn scanSky(Column column) {
            var chunk = chunk(column.x(), column.z());
            if (chunk == null) return new SkyColumn(maxY, List.of());
            var filters = new ArrayList<Filter>();
            int remaining = daylight;
            int x = column.x() & 15;
            int z = column.z() & 15;
            for (int section = chunk.sectionCount() - 1; section >= 0; section--) {
                if (chunk.isSectionEmpty(section)) continue;
                int baseY = minY + section * 16;
                for (int y = baseY + 15; y >= baseY; y--) {
                    var state = chunk.blockState(x, y, z, world.blockStates());
                    int opacity = opacity(state);
                    if (opacity >= remaining) return new SkyColumn(y, filters);
                    if (opacity > 0) {
                        filters.add(new Filter(y, opacity));
                        remaining -= opacity;
                    }
                }
            }
            return new SkyColumn(minY - 1, filters);
        }
    }
}
