package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;

import java.util.List;
import java.util.Set;

public final class PlayerCollision {
    public static final float STANDING_HEIGHT = 1.8F;
    public static final float CROUCHING_HEIGHT = 1.5F;
    public static final float SWIMMING_HEIGHT = 0.6F;
    public static final float WIDTH = 0.6F;
    private static final double TOLERANCE = 0.015;
    private static final double GROUND_PROBE = 0.05;
    private static final double DOOR_THICKNESS = 0.1825;
    private static final List<String> CARDINAL_DIRECTIONS = List.of("north", "east", "south", "west");
    private static final int HORIZONTAL_LIMIT = 30_000_000;
    private static final Set<String> FULL_BLOCKS = Set.of(
            "stone", "dirt", "grass_block", "cobblestone", "bedrock", "sand", "red_sand", "gravel",
            "deepslate", "cobbled_deepslate", "granite", "diorite", "andesite", "netherrack",
            "end_stone", "obsidian", "glass", "ice", "packed_ice", "blue_ice", "bricks",
            "brick_block", "stonebrick", "stone_bricks", "sandstone", "red_sandstone", "clay", "terracotta",
            "polished_andesite", "amethyst_block", "crafting_table", "furnace", "lit_furnace",
            "tnt", "mob_spawner", "crimson_stem", "warped_stem", "coarse_dirt", "podzol", "snow", "pumpkin",
            "polished_granite", "polished_diorite", "smooth_stone", "mossy_cobblestone", "polished_deepslate",
            "deepslate_tiles", "tuff", "calcite", "packed_mud", "chiseled_sandstone", "smooth_sandstone",
            "cut_sandstone", "soul_soil", "basalt", "blackstone", "polished_blackstone", "nether_brick",
            "red_nether_brick", "smooth_quartz", "prismarine", "dark_prismarine", "sea_lantern", "glowstone",
            "bookshelf", "gilded_blackstone", "crying_obsidian", "sponge", "magma", "hardened_clay");

    private PlayerCollision() {}

    public static boolean insideHorizontalBounds(float x, float z) {
        return Math.abs(x) < HORIZONTAL_LIMIT && Math.abs(z) < HORIZONTAL_LIMIT;
    }

    public static boolean collides(World world, double x, double feetY, double z, float height) {
        Box player = body(x, feetY, z, height);
        if (!intersectsTerrain(world, player)) return false;
        double top = Math.ceil(feetY);
        if (top == feetY || top - feetY > GROUND_PROBE) return true;
        int y = floor(feetY);
        if (y < world.settings().minY() || y > world.settings().maxY()) return true;
        boolean leaves = false;
        for (int bx = floor(player.minX); bx <= floor(player.maxX); bx++) {
            for (int bz = floor(player.minZ); bz <= floor(player.maxZ); bz++) {
                BlockState state = world.blockState(bx, y, bz);
                if (isLeaves(vanillaName(state))) leaves = true;
                else if (intersectsBlock(world, player, state, bx, y, bz)) return true;
            }
        }
        return !leaves || intersectsTerrain(world, body(x, top, z, height));
    }

    public static boolean meleeLineClear(World world, double x, double y, double z,
                                         double toX, double toY, double toZ) {
        var path = new Segment(x, y, z, toX - x, toY - y, toZ - z);
        int bottom = Math.max(world.settings().minY(), floor(Math.min(y, toY)) - 1);
        int top = Math.min(world.settings().maxY(), floor(Math.max(y, toY)));
        for (int bx = floor(Math.min(x, toX)); bx <= floor(Math.max(x, toX)); bx++) {
            for (int bz = floor(Math.min(z, toZ)); bz <= floor(Math.max(z, toZ)); bz++) {
                if (path.entry(bx, bottom, bz, bx + 1, top + 1, bz + 1) > 1) continue;
                if (world.loadedChunk(bx >> 4, bz >> 4).isEmpty()) return false;
                for (int by = bottom; by <= top; by++) {
                    if (path.entry(bx, by, bz, bx + 1, by + 1.5, bz + 1) > 1) continue;
                    if (path.blockEntry(world, world.blockState(bx, by, bz), bx, by, bz) <= 1) return false;
                }
            }
        }
        return true;
    }

    public static boolean unobstructed(World world, double fromX, double fromY, double fromZ,
                                       double toX, double toY, double toZ) {
        double dx = toX - fromX;
        double dy = toY - fromY;
        double dz = toZ - fromZ;
        int steps = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.1);
        for (int step = 1; step <= steps; step++) {
            double fraction = (double) step / steps;
            double x = fromX + dx * fraction;
            double y = fromY + dy * fraction;
            double z = fromZ + dz * fraction;
            if (intersectsTerrain(world, new Box(x - 0.01, y - 0.01, z - 0.01, x + 0.01, y + 0.01, z + 0.01))) {
                return false;
            }
        }
        return true;
    }

    public static boolean overlapsPlacement(World world, BlockPosition position, BlockState state,
                                             double x, double feetY, double z, float height) {
        Box body = body(x, feetY, z, height);
        if (hasKnownShape(vanillaName(state))) {
            return intersectsBlock(world, body, state, position.x(), position.y(), position.z());
        }
        return body.intersects(position.x(), position.y(), position.z(),
                position.x() + 1, position.y() + 1, position.z() + 1);
    }

    public static boolean supportsAttachment(BlockState state, boolean topFace) {
        String name = vanillaName(state);
        return isFullBlock(name) || (topFace && name.endsWith("_slab")
                && "top".equals(state.properties().get("minecraft:vertical_half")));
    }

    private static Box body(double x, double feetY, double z, float height) {
        double radius = WIDTH / 2.0 - TOLERANCE;
        return new Box(x - radius, feetY + TOLERANCE, z - radius,
                x + radius, feetY + height - TOLERANCE, z + radius);
    }

    public static boolean canSlideAroundCorner(World world, double x, double y, double z,
                                               double toX, double toY, double toZ, float height) {
        double top = Math.max(y, toY);
        Box start = body(x, top, z, height);
        Box end = body(toX, top, toZ, height);
        if (y < top && intersectsTerrain(world, start.union(body(x, y, z, height)))) return false;
        if (toY < top && intersectsTerrain(world, end.union(body(toX, toY, toZ, height)))) return false;
        return clearSlide(world, start, body(toX, top, z, height), end)
                || clearSlide(world, start, body(x, top, toZ, height), end);
    }

    private static boolean clearSlide(World world, Box start, Box corner, Box end) {
        return !intersectsTerrain(world, start.union(corner)) && !intersectsTerrain(world, corner.union(end));
    }

    public static boolean grounded(World world, double x, double feetY, double z) {
        double radius = WIDTH / 2.0 - 0.00001;
        return intersectsTerrain(world, new Box(x - radius, feetY - GROUND_PROBE, z - radius,
                x + radius, feetY + TOLERANCE, z + radius));
    }

    public static boolean hasUnmodeledSupport(World world, double x, double feetY, double z) {
        int y = floor(feetY - GROUND_PROBE);
        if (y < world.settings().minY() || y > world.settings().maxY()) return false;
        double radius = WIDTH / 2.0 - TOLERANCE;
        for (int blockX = floor(x - radius); blockX <= floor(x + radius); blockX++) {
            for (int blockZ = floor(z - radius); blockZ <= floor(z + radius); blockZ++) {
                BlockState state = world.blockState(blockX, y, blockZ);
                String name = vanillaName(state);
                if (!name.equals("air") && !isWater(state.identifier())
                        && !name.equals("lava") && !name.equals("flowing_lava") && !hasKnownShape(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean inWater(World world, double x, double y, double z) {
        return inWater(world, x, y, z, true);
    }

    public static boolean submergedWithoutAir(World world, double x, double y, double z) {
        return inWater(world, x, y, z, false);
    }

    private static boolean inWater(World world, double x, double y, double z, boolean includeBubbleColumns) {
        int blockY = floor(y);
        if (blockY < world.settings().minY() || blockY > world.settings().maxY()) return false;
        BlockState state = world.blockState(floor(x), blockY, floor(z));
        if (!isWater(state.identifier())) return false;
        if (state.identifier().equals("minecraft:bubble_column")) return includeBubbleColumns;
        return y < blockY + fluidHeight(world, state, floor(x), blockY, floor(z), false);
    }

    public static HeatContact heatContact(World world, double x, double feetY, double z, float height) {
        Box body = body(x, feetY, z, height);
        int minY = Math.max(world.settings().minY(), floor(body.minY));
        int maxY = Math.min(world.settings().maxY(), floor(body.maxY));
        HeatContact contact = HeatContact.NONE;
        for (int by = minY; by <= maxY; by++) {
            for (int bx = floor(body.minX); bx <= floor(body.maxX); bx++) {
                for (int bz = floor(body.minZ); bz <= floor(body.maxZ); bz++) {
                    BlockState state = world.blockState(bx, by, bz);
                    String id = state.identifier();
                    if (isLava(id) && body.intersects(bx, by, bz, bx + 1,
                            by + fluidHeight(world, state, bx, by, bz, true), bz + 1)) return HeatContact.LAVA;
                    if (isWater(id) && body.intersects(bx, by, bz, bx + 1,
                            by + (id.equals("minecraft:bubble_column") ? 1 : fluidHeight(world, state, bx, by, bz, false)),
                            bz + 1)) contact = HeatContact.WATER;
                    if (contact == HeatContact.NONE && (id.equals("minecraft:fire") || id.equals("minecraft:soul_fire"))
                            && body.intersects(bx, by, bz, bx + 1, by + 1, bz + 1)) contact = HeatContact.FIRE;
                }
            }
        }
        return contact;
    }

    public enum ContactHazard { NONE, CACTUS, MAGMA }

    public static ContactHazard contactHazard(World world, double x, double feetY, double z, float height) {
        double radius = WIDTH / 2.0 + TOLERANCE;
        int low = Math.max(world.settings().minY(), floor(feetY - GROUND_PROBE));
        int high = Math.min(world.settings().maxY(), floor(feetY + height - TOLERANCE));
        boolean magma = false;
        for (int bx = floor(x - radius); bx <= floor(x + radius); bx++) {
            for (int bz = floor(z - radius); bz <= floor(z + radius); bz++) {
                if (world.loadedChunk(bx >> 4, bz >> 4).isEmpty()) continue;
                for (int by = low; by <= high; by++) {
                    String block = world.blockState(bx, by, bz).identifier();
                    if (block.equals("minecraft:cactus") && Math.abs(bx + 0.5 - x) <= radius + 0.4375
                            && Math.abs(bz + 0.5 - z) <= radius + 0.4375) return ContactHazard.CACTUS;
                    if (block.equals("minecraft:magma") && Math.abs(feetY - by - 1) <= GROUND_PROBE
                            && Math.abs(bx + 0.5 - x) < 0.5 + WIDTH / 2.0
                            && Math.abs(bz + 0.5 - z) < 0.5 + WIDTH / 2.0) magma = true;
                }
            }
        }
        return magma ? ContactHazard.MAGMA : ContactHazard.NONE;
    }

    public enum HeatContact { NONE, WATER, FIRE, LAVA }

    private static double fluidHeight(World world, BlockState state, int x, int y, int z, boolean lava) {
        if (y < world.settings().maxY()) {
            String above = world.blockState(x, y + 1, z).identifier();
            if (lava ? isLava(above) : isWater(above)) return 1;
        }
        Object property = state.properties().get("liquid_depth");
        int level = property instanceof Number depth ? depth.intValue() : 0;
        return level >= 8 ? 1 : (8 - level) / 9.0;
    }

    private static boolean isLava(String identifier) {
        return identifier.equals("minecraft:lava") || identifier.equals("minecraft:flowing_lava");
    }

    private static boolean isWater(String identifier) {
        return identifier.equals("minecraft:water") || identifier.equals("minecraft:flowing_water")
                || identifier.equals("minecraft:bubble_column");
    }

    public static boolean safeLanding(World world, BlockPosition feet) {
        if (!world.rules().contains(feet.x(), feet.z())) return false;
        double x = feet.x() + 0.5;
        double z = feet.z() + 0.5;
        int y = feet.y();
        return !world.closed() && y > world.settings().minY() && y < world.settings().maxY()
                && insideHorizontalBounds((float) x, (float) z)
                && safeStanding(world, x, y, z);
    }

    public static boolean safeStanding(World world, double x, double feetY, double z) {
        if (!grounded(world, x, feetY, z) || collides(world, x, feetY, z, STANDING_HEIGHT)
                || heatContact(world, x, feetY, z, STANDING_HEIGHT) != HeatContact.NONE) return false;
        int supportY = floor(feetY - GROUND_PROBE);
        if (supportY < world.settings().minY() || supportY > world.settings().maxY()) return false;
        String support = world.blockState(floor(x), supportY, floor(z)).identifier();
        return !support.equals("minecraft:magma") && !support.equals("minecraft:cactus");
    }

    public static boolean canStand(World world, double x, double feetY, double z, float width, float height) {
        return intersectsTerrain(world, new Box(x - TOLERANCE, feetY - GROUND_PROBE, z - TOLERANCE,
                x + TOLERANCE, feetY, z + TOLERANCE))
                && bodyClear(world, x, feetY, z, width, height) && heatContact(world, x, feetY, z, height) == HeatContact.NONE;
    }

    public static boolean bodyClear(World world, double x, double feetY, double z, float width, float height) {
        double radius = width / 2.0 - TOLERANCE;
        Box body = new Box(x - radius, feetY + TOLERANCE, z - radius,
                x + radius, feetY + height - TOLERANCE, z + radius);
        return !intersectsTerrain(world, body);
    }

    public static boolean clearDropPath(World world, float x, float y, float z, float nextX, float nextY, float nextZ) {
        double r = 0.125;
        var path = new Box(Math.min(x, nextX) - r, y, Math.min(z, nextZ) - r,
                Math.max(x, nextX) + r, nextY + 2 * r, Math.max(z, nextZ) + r);
        for (int cx = floor(path.minX) >> 4; cx <= floor(path.maxX) >> 4; cx++) {
            for (int cz = floor(path.minZ) >> 4; cz <= floor(path.maxZ) >> 4; cz++) {
                if (world.loadedChunk(cx, cz).isEmpty()) return false;
            }
        }
        return !intersectsTerrain(world, path);
    }

    public static float dropFloor(World world, float x, float y, float z, float target) {
        double radius = 0.125;
        for (int cx = floor(x - radius) >> 4; cx <= floor(x + radius) >> 4; cx++) {
            for (int cz = floor(z - radius) >> 4; cz <= floor(z + radius) >> 4; cz++) {
                if (world.loadedChunk(cx, cz).isEmpty()) return y;
            }
        }
        if (!intersectsTerrain(world, new Box(x - radius, target, z - radius, x + radius, y, z + radius)))
            return target;
        if (intersectsTerrain(world, new Box(x - radius, y - 0.0001, z - radius, x + radius, y, z + radius)))
            return y;
        float low = target;
        float high = y;
        while (high - low > 0.0001F) {
            float middle = (low + high) * 0.5F;
            if (middle == high || middle == low) break;
            if (intersectsTerrain(world, new Box(x - radius, middle, z - radius, x + radius, y, z + radius)))
                low = middle;
            else high = middle;
        }
        return Math.round(high * 16F) / 16F;
    }

    private static boolean intersectsTerrain(World world, Box box) {
        int minY = Math.max(world.settings().minY(), floor(box.minY) - 1);
        int maxY = Math.min(world.settings().maxY(), floor(box.maxY));
        for (int y = minY; y <= maxY; y++) {
            for (int x = floor(box.minX); x <= floor(box.maxX); x++) {
                for (int z = floor(box.minZ); z <= floor(box.maxZ); z++) {
                    if (intersectsBlock(world, box, x, y, z)) return true;
                }
            }
        }
        return false;
    }

    private static boolean intersectsBlock(World world, Box body, int x, int y, int z) {
        return intersectsBlock(world, body, world.blockState(x, y, z), x, y, z);
    }

    private static boolean intersectsBlock(World world, Probe body, BlockState state, int x, int y, int z) {
        String name = vanillaName(state);
        if (isFullBlock(name) || isLeaves(name)) return body.intersects(x, y, z, x + 1, y + 1, z + 1);
        if (name.equals("hopper")) {
            return body.intersects(x, y + 0.625, z, x + 1, y + 1, z + 0.125)
                    | body.intersects(x, y + 0.625, z + 0.875, x + 1, y + 1, z + 1)
                    | body.intersects(x, y + 0.625, z + 0.125, x + 0.125, y + 1, z + 0.875)
                    | body.intersects(x + 0.875, y + 0.625, z + 0.125, x + 1, y + 1, z + 0.875)
                    | body.intersects(x + 0.125, y + 0.25, z + 0.125, x + 0.875, y + 0.625, z + 0.875)
                    | body.intersects(x + 0.375, y, z + 0.375, x + 0.625, y + 0.25, z + 0.625);
        }
        if (name.equals("cactus")) return body.intersects(x + 0.0625, y, z + 0.0625,
                x + 0.9375, y + 1, z + 0.9375);
        if (name.equals("soul_sand") || name.equals("mud"))
            return body.intersects(x, y, z, x + 1, y + 0.875, z + 1);
        if ((name.equals("chest") || name.equals("ender_chest"))) return body.intersects(x + 0.0625, y, z + 0.0625,
                x + 0.9375, y + 0.875, z + 0.9375);
        if (name.endsWith("fence_gate")) {
            if (Boolean.TRUE.equals(state.properties().get("open_bit"))) return false;
            var facing = state.properties().get("minecraft:cardinal_direction");
            return "north".equals(facing) || "south".equals(facing)
                    ? body.intersects(x, y, z + 0.375, x + 1, y + 1.5, z + 0.625)
                    : body.intersects(x + 0.375, y, z, x + 0.625, y + 1.5, z + 1);
        }
        if (name.endsWith("trapdoor")) {
            if (!Boolean.TRUE.equals(state.properties().get("open_bit"))) {
                double bottom = Boolean.TRUE.equals(state.properties().get("upside_down_bit")) ? y + 1 - DOOR_THICKNESS : y;
                return body.intersects(x, bottom, z, x + 1, bottom + DOOR_THICKNESS, z + 1);
            }
            return switch ((int) state.properties().get("direction")) {
                case 0 -> body.intersects(x, y, z, x + DOOR_THICKNESS, y + 1, z + 1);
                case 1 -> body.intersects(x + 1 - DOOR_THICKNESS, y, z, x + 1, y + 1, z + 1);
                case 2 -> body.intersects(x, y, z, x + 1, y + 1, z + DOOR_THICKNESS);
                default -> body.intersects(x, y, z + 1 - DOOR_THICKNESS, x + 1, y + 1, z + 1);
            };
        }
        if (name.endsWith("_door")) return intersectsDoor(body, state, x, y, z);
        if (name.endsWith("_slab") || name.equals("stone_block_slab")) {
            boolean top = "top".equals(state.properties().get("minecraft:vertical_half"))
                    || Boolean.TRUE.equals(state.properties().get("top_slot_bit"));
            double bottom = y + (top ? 0.5 : 0);
            return body.intersects(x, bottom, z, x + 1, bottom + 0.5, z + 1);
        }
        if (name.endsWith("_stairs")) {
            return intersectsStairs(body, state, x, y, z);
        }
        if (name.endsWith("_chain")) {
            Object axis = state.properties().get("pillar_axis");
            double dx = "x".equals(axis) ? 0 : 0.40625;
            double dy = "y".equals(axis) ? 0 : 0.40625;
            double dz = "z".equals(axis) ? 0 : 0.40625;
            return body.intersects(x + dx, y + dy, z + dz, x + 1 - dx, y + 1 - dy, z + 1 - dz);
        }
        if (name.endsWith("_wall")) return intersectsWall(body, state, x, y, z);
        if (isFence(name) || thinBarrier(name)) {
            return intersectsConnectedBlock(world, body, state, x, y, z, thinBarrier(name));
        }
        if (name.endsWith("_carpet") || name.equals("carpet")) {
            return body.intersects(x, y, z, x + 1, y + 0.0625, z + 1);
        }
        if (name.equals("farmland") || name.equals("dirt_path") || name.equals("grass_path")) {
            return body.intersects(x, y, z, x + 1, y + 0.9375, z + 1);
        }
        return false;
    }

    private static boolean intersectsDoor(Probe body, BlockState state, int x, int y, int z) {
        if (!(state.properties().getOrDefault("minecraft:cardinal_direction", "south") instanceof String facing)) return false;
        int direction = CARDINAL_DIRECTIONS.indexOf(facing);
        if (direction < 0) return false;
        if (Boolean.TRUE.equals(state.properties().get("open_bit"))) {
            direction = (direction + (Boolean.TRUE.equals(state.properties().get("door_hinge_bit")) ? 3 : 1)) % 4;
        }
        return switch (direction) {
            case 0 -> body.intersects(x, y, z + 1 - DOOR_THICKNESS, x + 1, y + 1, z + 1);
            case 1 -> body.intersects(x, y, z, x + DOOR_THICKNESS, y + 1, z + 1);
            case 2 -> body.intersects(x, y, z, x + 1, y + 1, z + DOOR_THICKNESS);
            default -> body.intersects(x + 1 - DOOR_THICKNESS, y, z, x + 1, y + 1, z + 1);
        };
    }

    private static boolean intersectsStairs(Probe body, BlockState state, int x, int y, int z) {
        boolean upsideDown = Boolean.TRUE.equals(state.properties().get("upside_down_bit"));
        double base = y + (upsideDown ? 0.5 : 0);
        boolean bottom = body.intersects(x, base, z, x + 1, base + 0.5, z + 1);
        if (bottom && body instanceof Box) return true;
        double step = y + (upsideDown ? 0 : 0.5);
        Object direction = state.properties().get("weirdo_direction");
        if (!(direction instanceof Number facing)) return false;
        int front = facing.intValue();
        int left = switch (front) {
            case 0 -> 3;
            case 1 -> 2;
            case 2 -> 0;
            case 3 -> 1;
            default -> -1;
        };
        if (left < 0) return false;
        Box main = stairHalf(front, x, step, z);
        Object corner = state.properties().get("minecraft:corner");
        if (!(corner instanceof String shape) || shape.equals("none")) return body.intersects(main);

        Box side = stairHalf(shape.endsWith("_left") ? left : (left ^ 1), x, step, z);
        return shape.startsWith("outer_") ? body.intersects(main.overlap(side))
                : body.intersects(main) | body.intersects(side);
    }

    private static Box stairHalf(int direction, int x, double y, int z) {
        return new Box(x + (direction == 0 ? 0.5 : 0), y, z + (direction == 2 ? 0.5 : 0),
                x + (direction == 1 ? 0.5 : 1), y + 0.5, z + (direction == 3 ? 0.5 : 1));
    }

    private static boolean thinBarrier(String name) {
        return name.endsWith("_bars") || name.endsWith("glass_pane");
    }

    private static boolean intersectsWall(Probe body, BlockState state, int x, int y, int z) {
        var props = state.properties();
        double top = y + 1.5;
        boolean hit = Boolean.TRUE.equals(props.get("wall_post_bit"))
                && body.intersects(x + 0.25, y, z + 0.25, x + 0.75, top, z + 0.75);
        if (wallArm(props.get("wall_connection_type_west")))
            hit |= body.intersects(x, y, z + 0.3125, x + 0.5, top, z + 0.6875);
        if (wallArm(props.get("wall_connection_type_east")))
            hit |= body.intersects(x + 0.5, y, z + 0.3125, x + 1, top, z + 0.6875);
        if (wallArm(props.get("wall_connection_type_north")))
            hit |= body.intersects(x + 0.3125, y, z, x + 0.6875, top, z + 0.5);
        if (wallArm(props.get("wall_connection_type_south")))
            hit |= body.intersects(x + 0.3125, y, z + 0.5, x + 0.6875, top, z + 1);
        return hit;
    }

    private static boolean wallArm(Object type) {
        return "short".equals(type) || "tall".equals(type);
    }

    private static boolean intersectsConnectedBlock(World world, Probe body, BlockState state,
                                                     int x, int y, int z, boolean bars) {
        double inset = bars ? 0.4375 : 0.375;
        double top = y + (bars ? 1 : 1.5);
        double west = connects(world, state, "minecraft:connection_west", x - 1, y, z, bars) ? 0 : inset;
        double east = connects(world, state, "minecraft:connection_east", x + 1, y, z, bars) ? 1 : 1 - inset;
        double north = connects(world, state, "minecraft:connection_north", x, y, z - 1, bars) ? 0 : inset;
        double south = connects(world, state, "minecraft:connection_south", x, y, z + 1, bars) ? 1 : 1 - inset;
        return body.intersects(x + west, y, z + inset, x + east, top, z + 1 - inset)
                | body.intersects(x + inset, y, z + north, x + 1 - inset, top, z + south);
    }

    private static boolean connects(World world, BlockState state, String property, int x, int y, int z, boolean bars) {
        if (state.properties().get(property) instanceof Boolean connected) return connected;
        if (world.loadedChunk(x >> 4, z >> 4).isEmpty()) return false;
        String name = vanillaName(world.blockState(x, y, z));
        return isFullBlock(name) || (bars ? thinBarrier(name) : isFence(name) || name.endsWith("fence_gate"));
    }

    private static boolean isFence(String name) {
        return name.equals("fence") || name.endsWith("_fence");
    }

    private static boolean hasKnownShape(String name) {
        return isFullBlock(name) || (name.equals("chest") || name.equals("ender_chest")) || name.endsWith("_door") || name.endsWith("trapdoor")
                || name.endsWith("fence_gate") || name.endsWith("_sign") || name.equals("torch")
                || name.equals("cactus") || name.equals("hopper") || isLeaves(name)
                || thinBarrier(name) || name.endsWith("_chain") || name.endsWith("_wall")
                || name.equals("mud") || name.equals("soul_sand")
                || name.equals("dandelion") || name.equals("poppy") || name.equals("wheat")
                || name.equals("carrots") || name.equals("potatoes") || name.equals("beetroot")
                || name.equals("short_grass") || name.equals("tall_grass")
                || isFence(name) || name.endsWith("_slab") || name.endsWith("_stairs")
                || name.endsWith("_carpet") || name.equals("carpet") || name.equals("farmland")
                || name.equals("grass_path") || name.equals("dirt_path");
    }

    private static boolean isLeaves(String name) {
        return name.endsWith("_leaves") || name.equals("azalea_leaves_flowered");
    }

    private static boolean isFullBlock(String name) {
        return FULL_BLOCKS.contains(name) || ItemRegistry.solidBlock(name) || name.endsWith("_block") || name.endsWith("_terracotta")
                || name.endsWith("_stained_glass") || name.endsWith("_bricks")
                || name.endsWith("_log") || name.endsWith("_planks")
                || name.endsWith("_wool") || name.endsWith("_concrete") || name.endsWith("_ore")
                || name.contains("double") && name.endsWith("_slab");
    }

    private static String vanillaName(BlockState state) {
        String identifier = state.identifier();
        return identifier.startsWith("minecraft:") ? identifier.substring("minecraft:".length()) : "";
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private interface Probe {
        boolean intersects(double x1, double y1, double z1, double x2, double y2, double z2);

        default boolean intersects(Box other) {
            return intersects(other.minX, other.minY, other.minZ, other.maxX, other.maxY, other.maxZ);
        }
    }

    public static final class Segment implements Probe {
        private final double x, y, z, dx, dy, dz;
        private double nearest;

        public Segment(double x, double y, double z, double dx, double dy, double dz) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
        }

        public double entry(double x1, double y1, double z1, double x2, double y2, double z2) {
            double start = 0, end = 1;
            if (dx == 0) {
                if (x < x1 || x >= x2) return Double.POSITIVE_INFINITY;
            } else {
                start = Math.max(start, ((dx > 0 ? x1 : x2) - x) / dx);
                end = Math.min(end, ((dx > 0 ? x2 : x1) - x) / dx);
            }
            if (dy == 0) {
                if (y < y1 || y >= y2) return Double.POSITIVE_INFINITY;
            } else {
                start = Math.max(start, ((dy > 0 ? y1 : y2) - y) / dy);
                end = Math.min(end, ((dy > 0 ? y2 : y1) - y) / dy);
            }
            if (dz == 0) {
                if (z < z1 || z >= z2) return Double.POSITIVE_INFINITY;
            } else {
                start = Math.max(start, ((dz > 0 ? z1 : z2) - z) / dz);
                end = Math.min(end, ((dz > 0 ? z2 : z1) - z) / dz);
            }
            return start <= end && end > 0 ? start : Double.POSITIVE_INFINITY;
        }

        @Override
        public boolean intersects(double x1, double y1, double z1, double x2, double y2, double z2) {
            double time = entry(x1, y1, z1, x2, y2, z2);
            nearest = Math.min(time, nearest);
            return time <= 1;
        }

        public double blockEntry(World world, BlockState state, int bx, int by, int bz) {
            String id = state.identifier();
            if (id.equals("minecraft:air") || id.equals("minecraft:fire") || isWater(id) || isLava(id))
                return Double.POSITIVE_INFINITY;
            if (!hasKnownShape(vanillaName(state))) return entry(bx, by, bz, bx + 1, by + 1, bz + 1);
            nearest = Double.POSITIVE_INFINITY;
            intersectsBlock(world, this, state, bx, by, bz);
            return nearest;
        }

        public double waterEntry(World world, BlockState state, int bx, int by, int bz) {
            if (!isWater(state.identifier())) return Double.POSITIVE_INFINITY;
            double height = state.identifier().equals("minecraft:bubble_column") ? 1
                    : fluidHeight(world, state, bx, by, bz, false);
            return entry(bx, by, bz, bx + 1, by + height, bz + 1);
        }
    }

    private record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) implements Probe {
        Box union(Box other) {
            return new Box(Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
        }

        Box overlap(Box other) {
            return new Box(Math.max(minX, other.minX), Math.max(minY, other.minY), Math.max(minZ, other.minZ),
                    Math.min(maxX, other.maxX), Math.min(maxY, other.maxY), Math.min(maxZ, other.maxZ));
        }

        public boolean intersects(double x1, double y1, double z1, double x2, double y2, double z2) {
            return minX < x2 && maxX > x1 && minY < y2 && maxY > y1 && minZ < z2 && maxZ > z1;
        }
    }
}
