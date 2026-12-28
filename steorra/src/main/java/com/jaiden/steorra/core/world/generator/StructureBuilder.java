package com.jaiden.steorra.core.world.generator;

import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.chunk.Chunk;
import com.jaiden.steorra.api.world.generator.GenerationContext;

import java.util.HashMap;
import java.util.Map;

final class StructureBuilder {
    private final BlockStateRegistry blocks;
    private final Chunk chunk;
    private final Structures.Site site;
    private final int[][] heights;
    private final int x0, z0;
    private final Map<String, Integer> ids = new HashMap<>();

    StructureBuilder(GenerationContext context, Chunk chunk, Structures.Site site, int[][] heights) {
        this.blocks = context.blockStates();
        this.chunk = chunk;
        this.site = site;
        this.heights = heights;
        x0 = chunk.x() * 16 - site.x();
        z0 = chunk.z() * 16 - site.z();
        ids.put("air", chunk.airStateId());
    }

    void build() {
        switch (site.kind()) {
            case VILLAGE -> village();
            case TEMPLE -> temple();
            case SHIPWRECK -> shipwreck();
            case MINESHAFT -> mineshaft();
            case STRONGHOLD -> stronghold();
            case ANCIENT_CITY -> city();
        }
        var k = site.kind();
        put(k.dx, k.dy, k.dz, "chest");
    }

    private int id(String name) {
        return ids.computeIfAbsent(name, key -> {
            var type = blocks.type("minecraft:" + key);
            return blocks.stateId(type.defaultState());
        });
    }

    private void put(int x, int y, int z, String block) {
        if (x >= x0 && x < x0 + 16 && z >= z0 && z < z0 + 16)
            chunk.setBlockStateId(x - x0, site.y() + y, z - z0, id(block));
    }

    private void box(int ax, int ay, int az, int bx, int by, int bz, String block) {
        int left = Math.max(x0, ax), right = Math.min(x0 + 15, bx);
        int front = Math.max(z0, az), back = Math.min(z0 + 15, bz);
        if (left > right || front > back) return;
        int state = id(block);
        for (int x = left; x <= right; x++) for (int z = front; z <= back; z++)
            for (int y = ay; y <= by; y++) chunk.setBlockStateId(x - x0, site.y() + y, z - z0, state);
    }

    private void pad(int ax, int az, int bx, int bz, String material) {
        for (int x = Math.max(ax, x0); x <= Math.min(bx, x0 + 15); x++) {
            for (int z = Math.max(az, z0); z <= Math.min(bz, z0 + 15); z++) {
                int ground = heights[x - x0][z - z0] - site.y();
                box(x, Math.min(-4, ground), z, x, -1, z, "cobblestone");
                box(x, 1, z, x, Math.min(chunk.maxY() - site.y(), ground + 18), z, "air");
                put(x, 0, z, material);
            }
        }
    }

    private void village() {
        pad(-16, -16, 16, 16, "grass_block");
        box(-2, 0, -16, 2, 0, 16, "grass_path");
        box(-16, 0, -2, 16, 0, 2, "grass_path");
        house(-10, -10, 1);
        house(10, -10, 1);
        house(-10, 10, -1);
        box(6, 0, 6, 14, 0, 14, "oak_log");
        box(7, 0, 7, 13, 0, 13, "farmland");
        for (var state : blocks.type("minecraft:wheat").states()) {
            if (((Number) state.get("growth")).intValue() == 7) ids.put("wheat", blocks.stateId(state));
        }
        box(7, 1, 7, 13, 1, 13, "wheat");
        box(10, 0, 7, 10, 0, 13, "water");
        box(10, 1, 7, 10, 1, 13, "air");
        box(-2, 0, -2, 2, 1, 2, "cobblestone");
        box(-1, 1, -1, 1, 1, 1, "water");
        for (int x : new int[]{-2, 2}) for (int z : new int[]{-2, 2})
            box(x, 2, z, x, 4, z, "oak_fence");
        box(-2, 5, -2, 2, 5, 2, "spruce_planks");
        for (int side : new int[]{-1, 1}) {
            box(3 * side, 1, 4, 3 * side, 3, 4, "oak_fence");
            put(3 * side, 4, 4, "lantern");
            box(4, 1, 3 * side, 4, 3, 3 * side, "oak_fence");
            put(4, 4, 3 * side, "lantern");
        }
        box(6, 1, 6, 14, 1, 6, "oak_fence");
        box(6, 1, 14, 14, 1, 14, "oak_fence");
        box(14, 1, 7, 14, 1, 13, "oak_fence");
        box(6, 1, 7, 6, 1, 9, "oak_fence");
        box(6, 1, 11, 6, 1, 13, "oak_fence");
        box(6, 1, 4, 8, 1, 4, "hay_block");
        put(7, 2, 4, "hay_block");
        box(3, 0, 10, 5, 0, 10, "grass_path");
        box(-15, 1, 4, -12, 1, 4, "oak_planks");
        for (int post : new int[]{-15, -12}) box(post, 2, 4, post, 3, 4, "oak_fence");
        for (int i = -16; i <= -11; i++)
            box(i, 4, 3, i, 4, 5, (i & 1) == 0 ? "orange_terracotta" : "sandstone");
    }

    private void house(int x, int z, int door) {
        box(x - 4, 0, z - 3, x + 4, 0, z + 3, "cobblestone");
        box(x - 4, 1, z - 3, x + 4, 4, z + 3, x > 0 ? "stone_bricks" : "oak_planks");
        box(x - 3, 1, z - 2, x + 3, 4, z + 2, "air");
        for (int dx : new int[]{-4, 4}) {
            for (int dz : new int[]{-3, 3}) box(x + dx, 1, z + dz, x + dx, 4, z + dz, "oak_log");
            box(x + dx, 2, z - 1, x + dx, 3, z + 1, "glass_pane");
        }
        if (x > 0) {
            box(x - 5, 5, z - 4, x + 5, 5, z + 4, "stone_bricks");
            box(x - 4, 6, z - 3, x + 4, 6, z + 3, "dark_oak_planks");
            box(x - 3, 7, z - 2, x + 3, 7, z + 2, "dark_oak_planks");
            box(x + 2, 6, z - 2, x + 3, 10, z - 1, "cobblestone");
        } else if (z > 0) {
            for (int h = 0; h <= 4; h++)
                box(x - 5, 5 + h, z - 4 + h, x + 5, 5 + h, z + 4 - h, "oak_planks");
            box(x - 5, 9, z, x + 5, 9, z, "spruce_planks");
        } else {
            for (int h = 0; h <= 4; h++)
                box(x - 5 + h, 5 + h, z - 4 + h, x + 5 - h, 5 + h, z + 4 - h, "spruce_planks");
        }
        box(x, 1, z + 3 * door, x, 2, z + 3 * door, "air");
        for (int step = 4; step <= 8; step++) put(x, 0, z + step * door, "grass_path");
        put(x + 3, 1, z, "crafting_table");
        put(x + 3, 1, z - door, "furnace");
        put(x + 3, 2, z, "lantern");
    }

    private void temple() {
        pad(-10, -10, 10, 10, "sandstone");
        for (int i = 0; i < 9; i++) box(-9 + i, i + 1, -9 + i, 9 - i, i + 1, 9 - i, "sandstone");
        box(-5, 1, -5, 5, 4, 5, "air");
        box(-1, 1, 5, 1, 3, 9, "air");
        for (int side : new int[]{-6, 6}) {
            box(side - 2, 1, 5, side + 2, 9, 9, "cut_sandstone");
            box(side, 2, 9, side, 8, 9, "orange_terracotta");
            box(side - 1, 5, 9, side + 1, 5, 9, "orange_terracotta");
            put(side, 5, 9, "chiseled_sandstone");
        }
        box(-5, -6, -5, 5, -1, 5, "sandstone");
        box(-4, -4, -4, 4, -1, 4, "air");
        for (int i = 0; i <= 5; i++) {
            box(-2, -i, 3 - i, -1, -i, 3 - i, "cut_sandstone");
            box(-2, 1 - i, 3 - i, -1, 2, 3 - i, "air");
        }
        box(0, 0, -2, 0, 0, 2, "orange_terracotta");
        box(1, 0, 0, 3, 0, 0, "orange_terracotta");
        put(0, 0, 0, "blue_terracotta");
        put(-3, -4, -3, "lantern");
    }

    private void shipwreck() {
        for (int z = -9; z <= 9; z++) {
            int w = Math.min(3, 10 - Math.abs(z));
            box(-w, 0, z, w, 1, z, "dark_oak_planks");
            for (int side : new int[]{-w, w}) box(side, 2, z, side, z > 3 ? 2 : 4, z, "dark_oak_planks");
            if (z < -2) box(-w, 5, z, w, 5, z, "oak_planks");
        }
        box(-2, 2, -7, 2, 4, -3, "water");
        if (x0 <= 0 && x0 + 16 > 0) {
            for (int z = Math.max(-7, z0); z <= Math.min(7, z0 + 15); z++)
                box(0, Math.min(0, heights[-x0][z - z0] - site.y()), z, 0, 0, z, "dark_oak_log");
        }
        box(-1, 2, 0, -1, 10, 0, "dark_oak_log");
        box(-3, 8, 0, 2, 8, 0, "dark_oak_log");
        box(2, 2, 2, 3, 4, 5, "water");
        box(-2, 2, -8, 2, 4, -8, "dark_oak_planks");
    }

    private void mineshaft() {
        for (int x : new int[]{-8, 8}) {
            box(x - 1, 0, -25, x + 1, 0, 25, "oak_planks");
            box(x - 1, 1, -25, x + 1, 4, 25, "air");
            for (int z = -24; z <= 24; z += 6) {
                for (int dx : new int[]{-1, 1}) box(x + dx, 1, z, x + dx, 3, z, "oak_fence");
                box(x - 1, 4, z, x + 1, 4, z, "oak_planks");
                if (z % 12 == 0) put(x + 1, 3, z + 1, "web");
            }
            box(x, 1, -24, x, 1, 24, "rail");
        }
        for (int z : new int[]{-15, 3, 15}) {
            box(-18, 0, z - 1, 18, 0, z + 1, "oak_planks");
            box(-18, 1, z - 1, 18, 3, z + 1, "air");
            for (int x : new int[]{-8, 8}) box(x, 1, z - 1, x, 1, z + 1, "rail");
            put(0, 1, z - 1, "lantern");
        }
    }

    private void stronghold() {
        box(-20, 0, -6, 20, 7, 6, "stone_bricks");
        box(-19, 1, -5, -9, 6, 5, "air");
        box(9, 1, -5, 19, 6, 5, "air");
        box(-9, 1, -1, 9, 4, 1, "air");
        box(-18, 1, -5, -10, 4, -5, "bookshelf");
        box(-18, 1, 5, -10, 4, 5, "bookshelf");
        for (int x = -6; x <= 6; x += 4) {
            box(x, 1, -2, x, 3, -2, "iron_bars");
            put(x, 1, 1, "lantern");
        }
        box(-1, 1, 1, 1, 4, 15, "air");
        box(-1, 0, 1, 1, 0, 15, "mossy_stone_bricks");
        for (int i = -1; i <= 1; i++) {
            frame(14 + i, -2, "south");
            frame(14 + i, 2, "north");
            frame(12, i, "east");
            frame(16, i, "west");
        }
        box(13, -1, -1, 15, -1, 1, "stone_bricks");
        box(13, 0, -1, 15, 0, 1, "lava");
        put(18, 1, 4, "lantern");
    }

    private void frame(int x, int z, String direction) {
        if (x < x0 || x >= x0 + 16 || z < z0 || z >= z0 + 16) return;
        for (var state : blocks.type("minecraft:end_portal_frame").states()) {
            if (direction.equals(state.get("minecraft:cardinal_direction")) && Boolean.FALSE.equals(state.get("end_portal_eye_bit"))) {
                chunk.setBlockStateId(x - x0, site.y() + 1, z - z0, blocks.stateId(state));
                return;
            }
        }
    }

    private void city() {
        box(-24, 0, -24, 24, 14, 24, "air");
        box(-24, -1, -24, 24, 0, 24, "sculk");
        box(-3, 0, -24, 3, 0, 24, "deepslate_tiles");
        box(-24, 0, -3, 24, 0, 3, "deepslate_tiles");
        for (int x : new int[]{-14, 14}) for (int z : new int[]{-14, 14}) {
            box(x - 6, 0, z - 6, x + 6, 0, z + 6, "deepslate_bricks");
            for (int dx : new int[]{-5, 5}) for (int dz : new int[]{-5, 5}) {
                int h = 3 + Math.floorMod(OverworldGenerator.coordinateSeed(site.x(), x + dx, z + dz), 5);
                box(x + dx, 1, z + dz, x + dx, h, z + dz, "polished_deepslate");
                put(x + dx, h + 1, z + dz, "soul_lantern");
            }
            box(x - 4, 1, z - 5, x + 4, 2, z - 5, "deepslate_bricks");
            put(x, 1, z, "sculk_catalyst");
        }
        for (int side : new int[]{-6, 6}) box(side, 1, -1, side, 12, 1, "reinforced_deepslate");
        box(-6, 12, -1, 6, 13, 1, "reinforced_deepslate");
        box(-6, 1, -1, 6, 1, 1, "reinforced_deepslate");
    }
}
