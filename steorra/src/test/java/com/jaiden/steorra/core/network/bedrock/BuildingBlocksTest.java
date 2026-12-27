package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.core.gameplay.block.MiningTool;
import com.jaiden.steorra.core.gameplay.block.VanillaBlockBreakRegistry;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingStackCodec;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BuildingBlocksTest {
    private static final BedrockVanillaBlockData.LoadedBlockData DATA = BedrockVanillaBlockData.load();
    private final BlockPosition pos = new BlockPosition(8, 64, 8);
    private final World world = new World(WorldSettings.overworld("build", 1L, 1, pos),
            DATA.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
    private final BuildingStorage storage = new BuildingStorage(world, null);

    @AfterEach
    void close() { world.close(false); }

    private BlockState block(String name) {
        return world.blockStates().type("minecraft:" + name).defaultState();
    }

    private BlockState place(String name, int face) {
        var stack = new Stack(ItemRegistry.materialIndex("minecraft:" + name), 1);
        var item = BedrockBuilding.stack(world, stack, DATA.runtimeIds());
        var clicked = new BedrockBinary.BlockPosition(face == 5 ? 7 : 8, face == 1 ? 63 : 64, face == 3 ? 7 : 8);
        world.setBlockState(clicked.x(), clicked.y(), clicked.z(), block("stone"));
        var use = new BedrockInventory.ItemUse(0, clicked, face, 0, 0, item);
        var placement = BedrockBuilding.resolvePlacement(world, use, pos, 0);
        assertNotNull(placement, name);
        world.setBlockState(8, 64, 8, placement.replacement());
        return world.blockState(8, 64, 8);
    }

    @Test
    void newMaterialsRoundTripThroughCreativePlacementAndDrops() throws IOException {
        var catalogue = BedrockItems.catalogue(world, DATA.runtimeIds());
        for (int i = 854; i < 954; i++) {
            var material = ItemRegistry.MATERIALS.get(i);
            String id = material.identifier();
            assertTrue(material.block(), id);
            var stack = new Stack(i, 1);
            var item = BedrockBuilding.stack(world, stack, DATA.runtimeIds());
            var bytes = new ByteArrayOutputStream();
            BuildingStackCodec.write(new DataOutputStream(bytes), stack);
            assertEquals(stack, BuildingStackCodec.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), true, true));
            assertTrue(catalogue.contains(item), id);
            assertEquals(stack, BedrockItems.resolve(world, item, DATA.runtimeIds()), id);
            var state = place(id.substring(10), 1);
            assertEquals(id, state.identifier());
            assertSame(state, DATA.runtimeIds().state(DATA.runtimeIds().runtimeId(state)));
            assertTrue(VanillaBlockBreakRegistry.profile(state).canHarvest(MiningTool.DIAMOND_PICKAXE), id);
            int before = storage.drops().size();
            var change = world.updateBlockStateId(8, 64, 8, world.blockStates().stateId(block("air"))).orElseThrow();
            storage.dropMinedBlock(change);
            boolean noDrop = id.endsWith("glass_pane") || id.endsWith(":reinforced_deepslate");
            assertEquals(before + (noDrop ? 0 : 1), storage.drops().size(), id);
            if (!noDrop) assertEquals(stack, storage.drops().getLast().stack(), id);
        }
    }

    @Test
    void wallsFollowNeighborsAcrossChunkBoundary() {
        world.setBlockState(15, 64, 8, block("brick_wall"));
        assertEquals(1, world.loadedChunkCount());
        assertEquals(true, world.blockState(15, 64, 8).get("wall_post_bit"));
        world.setBlockState(16, 64, 8, block("andesite_wall"));
        world.setBlockState(14, 64, 8, block("stone"));
        assertEquals("short", world.blockState(16, 64, 8).get("wall_connection_type_west"));
        assertEquals(false, world.blockState(15, 64, 8).get("wall_post_bit"));
        assertTrue(PlayerCollision.collides(world, 15.5, 65.2, 8.5, 1.8F));
        world.setBlockState(15, 65, 8, block("stone"));
        assertEquals("tall", world.blockState(15, 64, 8).get("wall_connection_type_east"));
        world.setBlockState(15, 65, 8, block("air"));
        world.setBlockState(16, 64, 8, block("air"));
        assertEquals("none", world.blockState(15, 64, 8).get("wall_connection_type_east"));
        assertEquals(true, world.blockState(15, 64, 8).get("wall_post_bit"));
    }

    @Test
    void panesAndBarsConnectAndSilkTouchRecoversGlass() {
        place("glass_pane", 1);
        world.setBlockState(9, 64, 8, block("red_stained_glass_pane"));
        assertEquals(true, world.blockState(8, 64, 8).get("minecraft:connection_east"));
        var change = world.updateBlockStateId(9, 64, 8, world.blockStates().stateId(block("air"))).orElseThrow();
        assertEquals(false, world.blockState(8, 64, 8).get("minecraft:connection_east"));
        var silk = new ItemMetadata("", "", List.of(), CompoundTag.empty(), CompoundTag.empty(),
                Map.of("silk_touch", 1), false, false, 0, null, 0);
        storage.dropMinedBlock(change, new Stack(ItemRegistry.WOODEN_PICKAXE_INDEX, 1).withMetadata(silk));
        assertEquals(ItemRegistry.materialIndex("minecraft:red_stained_glass_pane"),
                storage.drops().getFirst().stack().materialIndex());
        world.setBlockState(9, 64, 8, block("iron_bars"));
        world.setBlockState(10, 64, 8, block("waxed_oxidized_copper_bars"));
        assertEquals(true, world.blockState(9, 64, 8).get("minecraft:connection_east"));
    }

    @Test
    void recipesConsumeTheExactIngredients() {
        int checked = 0;
        for (var recipe : CraftingRecipe.recipes(CraftingRecipe.Station.TABLE)) {
            int output = recipe.output().materialIndex();
            if (output < 854 || output >= 954) continue;
            var inventory = BuildingInventory.empty();
            for (char symbol : new char[]{'M', 'S', 'T'}) {
                var inputs = recipe.materials(symbol);
                if (inputs.isEmpty()) continue;
                int count = recipe.shapeless() ? 1 : (int) String.join("", recipe.pattern()).chars()
                        .filter(c -> c == symbol).count();
                inventory = inventory.insert(new Stack(inputs.getFirst(), count)).inventory();
            }
            var result = recipe.craft(inventory, 1);
            assertNull(result.error(), recipe.title());
            assertEquals(List.of(recipe.output()), result.inventory().slots().stream().filter(s -> s.count() > 0).toList());
            checked++;
        }
        assertEquals(95, checked);
    }

    @Test
    void placementAxesAndRecipes() {
        assertEquals("x", place("iron_chain", 5).get("pillar_axis"));
        world.setBlockState(8, 64, 8, block("air"));
        assertEquals("z", place("copper_chain", 3).get("pillar_axis"));
        world.setBlockState(8, 64, 8, block("air"));
        assertEquals("north", place("lit_pumpkin", 1).get("minecraft:cardinal_direction"));
        var recipes = CraftingRecipe.recipes(CraftingRecipe.Station.TABLE);
        assertTrue(recipes.stream().anyMatch(r -> r.output().materialIndex() == ItemRegistry.materialIndex("minecraft:glass_pane")
                && r.outputCount() == 16 && r.matchesCosts(Map.of(ItemRegistry.materialIndex("minecraft:glass"), 6), 1)));
        assertTrue(recipes.stream().anyMatch(r -> r.output().materialIndex() == ItemRegistry.materialIndex("minecraft:stone_brick_wall")
                && r.outputCount() == 6 && r.matchesCosts(Map.of(ItemRegistry.materialIndex("minecraft:stone_bricks"), 6), 1)));
    }
}
