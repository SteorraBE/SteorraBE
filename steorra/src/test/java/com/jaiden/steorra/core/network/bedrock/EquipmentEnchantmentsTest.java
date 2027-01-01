package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.item.ItemBuilder;
import com.jaiden.steorra.api.item.VanillaEnchantments;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.gameplay.EquipmentWorkstation;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.SurvivalSlots;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EquipmentEnchantmentsTest {
    private static Stack enchanted(String item, String key, int level) {
        return ItemBuilder.of("minecraft:" + item).enchant("minecraft:" + key, level).build();
    }

    @Test
    void tableRollsAndFishingCoverDistinctValidEnchantments() {
        var table = new HashSet<String>();
        var books = new HashSet<String>();
        var book = ItemBuilder.of("minecraft:book").build();
        boolean triple = false;
        for (int roll = 0; roll < 256; roll++) {
            var choices = EquipmentWorkstation.enchantments(book, 15, roll * 7919L);
            assertEquals(3, choices.size());
            for (var choice : choices) {
                var enchants = choice.result().metadata().enchantments();
                assertEquals(choice.level(), enchants.get("minecraft:" + choice.key()));
                assertTrue(enchants.size() <= 3);
                triple |= enchants.size() == 3;
                assertFalse(enchants.containsKey("minecraft:silk_touch") && enchants.containsKey("minecraft:fortune"));
                assertTrue(enchants.keySet().stream().filter(k -> k.endsWith("protection")).count() <= 1);
                table.addAll(enchants.keySet());
            }
        }
        for (int pick = 50; pick < 100; pick++)
            books.addAll(FishingHook.loot(0, pick, 0).metadata().enchantments().keySet());
        assertTrue(triple);
        assertEquals(25, table.size());
        assertEquals(31, books.size());
        assertTrue(books.containsAll(table));
        assertTrue(books.stream().allMatch(k -> VanillaEnchantments.id(k) >= 0));
        assertTrue(books.removeAll(table));
        assertEquals(java.util.Set.of("minecraft:mending", "minecraft:binding", "minecraft:vanishing",
                "minecraft:frost_walker", "minecraft:soul_speed", "minecraft:swift_sneak"), books);
    }

    @Test
    void anvilChecksBothDirectionsAndArmorSlots() {
        for (var pair : List.of(List.of("bow", "mending", "infinity"),
                List.of("diamond_boots", "frost_walker", "depth_strider"),
                List.of("diamond_sword", "sharpness", "bane_of_arthropods"))) {
            for (int i = 1; i <= 2; i++) assertNull(EquipmentWorkstation.anvil(
                    enchanted(pair.getFirst(), pair.get(i), 1), enchanted("enchanted_book", pair.get(3 - i), 1), null));
        }
        var swift = enchanted("enchanted_book", "swift_sneak", 3);
        assertNull(EquipmentWorkstation.anvil(ItemBuilder.of("minecraft:diamond_boots").build(), swift, null));
        assertNotNull(EquipmentWorkstation.anvil(ItemBuilder.of("minecraft:diamond_leggings").build(), swift, null));
        var sword = enchanted("diamond_sword", "bane_of_arthropods", 4);
        assertEquals(16, EnchantmentRegistry.global().attackDamage(sword, "minecraft:spider", 6));
        assertEquals(6, EnchantmentRegistry.global().attackDamage(sword, "minecraft:player", 6));
    }

    private static World world() {
        var data = BedrockVanillaBlockData.load();
        return new World(WorldSettings.overworld("enchants", 1L, 1, new BlockPosition(0, 64, 0)),
                data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
    }

    private static SteorraPlayer player(World world) {
        var player = new SteorraPlayer(UUID.randomUUID(), "Player", "", new InetSocketAddress("127.0.0.1", 19132), 1, 1, world);
        player.updateInput(0.5F, 64 + BedrockProtocol.PLAYER_POSITION_OFFSET, 0.5F, 0, 0, 0, true, 1);
        return player;
    }

    @Test
    void mendingRepairsHeldAndEquippedGearBeforeAwardingRemainingXp() {
        try (var world = world()) {
            var player = player(world);
            var sword = ItemBuilder.of("minecraft:diamond_sword").damage(5).enchant("minecraft:mending", 1).build();
            var boots = ItemBuilder.of("minecraft:diamond_boots").damage(4).enchant("minecraft:mending", 1).build();
            player.setActiveInventory(BuildingInventory.empty().withSlot(0, sword).withSlot(1, sword));
            var empty = SurvivalSlots.EMPTY;
            player.setSurvivalSlots(new SurvivalSlots(List.of(Stack.EMPTY, Stack.EMPTY, Stack.EMPTY, boots),
                    empty.handGrid(), empty.tableGrid()));
            assertTrue(player.awardExperience(7));
            assertEquals(2, player.experience().points());
            assertEquals(0, player.inventory().held().damage());
            assertEquals(0, player.survivalSlots().armor().get(3).damage());
            assertEquals(5, player.activeInventory().slots().get(1).damage());
            assertTrue(player.takeMendingUpdate());
            assertFalse(player.takeMendingUpdate());
        }
    }

    @Test
    void armorMovementBonusesOnlyApplyInMatchingConditions() {
        try (var world = world()) {
            var actor = player(world);
            var empty = SurvivalSlots.EMPTY;
            var leggings = enchanted("diamond_leggings", "swift_sneak", 3);
            var boots = ItemBuilder.of("minecraft:diamond_boots").enchant("minecraft:depth_strider", 3)
                    .enchant("minecraft:soul_speed", 2).build();
            actor.setSurvivalSlots(new SurvivalSlots(List.of(Stack.EMPTY, Stack.EMPTY, leggings, boots),
                    empty.handGrid(), empty.tableGrid()));
            var standing = BedrockPlayerMovement.Posture.STANDING;
            assertEquals(1F, SessionSurvival.movementMultiplier(actor, standing));
            assertEquals(2.5F, SessionSurvival.movementMultiplier(actor, BedrockPlayerMovement.Posture.CROUCHING));
            world.setBlockState(0, 63, 0, world.blockStates().type("minecraft:soul_soil").defaultState());
            assertEquals(1.51F, SessionSurvival.movementMultiplier(actor, standing), 0.001F);
            world.setBlockState(0, 63, 0, world.blockStates().type("minecraft:stone").defaultState());
            world.setBlockState(0, 64, 0, world.blockStates().type("minecraft:water").defaultState());
            assertEquals(1.6F, SessionSurvival.movementMultiplier(actor, standing), 0.001F);
            actor.setSurvivalSlots(empty);
            assertEquals(1F, SessionSurvival.movementMultiplier(actor, standing));
        }
    }

    @Test
    void bindingPreventsSurvivalRemovalEvenWithoutPluginListeners() {
        try (var world = world()) {
            var session = new BedrockSession(new BedrockSessionTest.Transport());
            var actor = player(world);
            session.player = actor;
            var boots = enchanted("diamond_boots", "binding", 1);
            var empty = SurvivalSlots.EMPTY;
            var wearing = new SurvivalSlots(List.of(Stack.EMPTY, Stack.EMPTY, Stack.EMPTY, boots),
                    empty.handGrid(), empty.tableGrid());
            var next = new InventoryTransaction.Result(BuildingInventory.empty().withSlot(0, boots),
                    empty, List.of(), List.of(), null);
            var request = new BedrockInventory.Transaction(null, true);
            assertFalse(session.inventory.allowInventoryTransaction(request, BuildingInventory.empty(), wearing, next));
            actor.setGameMode(1);
            assertTrue(session.inventory.allowInventoryTransaction(request, BuildingInventory.empty(), wearing, next));
        }
    }

    @Test
    void frostWalkerMeltsOnlyUnchangedIce() {
        try (var world = world()) {
            var storage = new BuildingStorage(world, null);
            var water = world.blockStates().type("minecraft:water").defaultState();
            var stone = world.blockStates().type("minecraft:stone").defaultState();
            for (int x = 0; x <= 2; x++) world.setBlockState(x, 63, 0, water);
            world.setBlockState(2, 64, 0, stone);
            storage.frostWalk(player(world), 1);
            assertEquals("minecraft:frosted_ice", world.blockState(0, 63, 0).identifier());
            assertEquals(water, world.blockState(2, 63, 0));
            world.setBlockState(1, 63, 0, stone);
            for (int tick = 0; tick < 122; tick++) storage.tickBlocks();
            assertEquals(water, world.blockState(0, 63, 0));
            assertEquals(stone, world.blockState(1, 63, 0));
        }
    }
}
