package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockPacketCodec;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import io.netty.buffer.ByteBuf;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;

import static com.jaiden.steorra.core.network.bedrock.BedrockBinary.*;
import static org.junit.jupiter.api.Assertions.*;

class CreativeGroupsTest {
    private static BedrockInventory.ItemStack readStack(ByteBuf input) {
        var item = new BedrockInventory.ItemStack(readVarInt(input), input.readUnsignedShortLE(),
                readUnsignedVarInt(input), readVarInt(input));
        input.skipBytes(readUnsignedVarInt(input));
        return item;
    }

    @Test
    void catalogueKeepsItsNetworkIdsAndIconsBelongToTheirGroup() {
        var data = BedrockVanillaBlockData.load();
        var world = new World(WorldSettings.overworld("creative", 1L, 1, new BlockPosition(8, 64, 8)),
                data.blockStates(), new MemoryWorldProvider(), (context, chunk) -> {});
        var items = BedrockItems.catalogue(world, data.runtimeIds());
        var input = BedrockPacketCodec.encode(com.jaiden.steorra.core.network.bedrock.packet.CreativeGroup.content(items));
        try {
            int count = readUnsignedVarInt(input);
            String[] labels = new String[count];
            var icons = new BedrockInventory.ItemStack[count];
            boolean[] found = new boolean[count];
            for (int i = 0; i < count; i++) {
                int tab = input.readUnsignedByte();
                assertTrue(tab >= 1 && tab <= 4);
                String label = readString(input, 128);
                labels[i] = tab + "/" + label;
                icons[i] = readStack(input);
                assertEquals(label.isEmpty(), icons[i].itemId() == 0, label);
            }
            assertEquals(items.size(), readUnsignedVarInt(input));
            var groups = new HashMap<String, String>();
            for (int i = 0; i < items.size(); i++) {
                assertEquals(i + 1, readUnsignedVarInt(input));
                var item = readStack(input);
                var original = items.get(i);
                assertEquals(original.itemId(), item.itemId());
                assertEquals(original.metadata(), item.metadata());
                assertEquals(original.blockRuntimeId(), item.blockRuntimeId());
                int group = readUnsignedVarInt(input);
                assertTrue(group >= 0 && group < count);
                found[group] |= icons[group].itemId() == 0 || icons[group].equals(item);
                String id = ItemRegistry.MATERIALS.get(ItemRegistry.materialIndex(item.itemId())).identifier();
                groups.put(id, labels[group]);
            }
            assertFalse(input.isReadable());
            for (int i = 0; i < count; i++) assertTrue(found[i], labels[i]);
            assertEquals("1/itemGroup.name.walls", groups.get("minecraft:brick_wall"));
            assertEquals("1/itemGroup.name.glassPane", groups.get("minecraft:red_stained_glass_pane"));
            assertEquals("1/itemGroup.name.chains", groups.get("minecraft:iron_chain"));
            assertEquals("1/itemGroup.name.bars", groups.get("minecraft:oxidized_copper_bars"));
            assertEquals("2/itemGroup.name.log", groups.get("minecraft:oak_log"));
            assertEquals("3/itemGroup.name.pickaxe", groups.get("minecraft:diamond_pickaxe"));
            assertEquals("3/itemGroup.name.splashPotion", groups.get("minecraft:splash_potion"));
            assertEquals("4/itemGroup.name.sign", groups.get("minecraft:oak_sign"));
            System.out.println("Creative groups " + count + " entries " + items.size());
        } finally {
            input.release();
            world.close(false);
        }
    }

    @Test
    void smallCatalogueUsesDenseGroupIndices() {
        var block = new BedrockInventory.ItemStack(ItemRegistry.vanillaRuntimeId("minecraft:stone_brick_wall"), 1, 0, 1);
        var input = BedrockPacketCodec.encode(com.jaiden.steorra.core.network.bedrock.packet.CreativeGroup.content(List.of(block)));
        try {
            assertEquals(1, readUnsignedVarInt(input));
            assertEquals(1, input.readUnsignedByte());
            assertEquals("itemGroup.name.walls", readString(input, 128));
            assertEquals(block, readStack(input));
            assertEquals(1, readUnsignedVarInt(input));
            assertEquals(1, readUnsignedVarInt(input));
            assertEquals(block, readStack(input));
            assertEquals(0, readUnsignedVarInt(input));
            assertFalse(input.isReadable());
        } finally {
            input.release();
        }
    }
}
