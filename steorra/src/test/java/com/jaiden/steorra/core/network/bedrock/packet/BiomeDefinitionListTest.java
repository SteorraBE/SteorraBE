package com.jaiden.steorra.core.network.bedrock.packet;

import com.jaiden.steorra.api.world.VanillaBiomeIds;
import com.jaiden.steorra.core.network.bedrock.BedrockBinary;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class BiomeDefinitionListTest {
    @Test
    void packetUsesVanillaSentinelForEveryBuiltInBiome() throws Exception {
        var data = BiomeDefinitionListPacket.encode();
        try {
            int size = BedrockBinary.readUnsignedVarInt(data);
            var seen = new HashSet<Integer>();
            for (int i = 0; i < size; i++) {
                assertEquals(i, data.readUnsignedShortLE());
                assertEquals(0xFFFF, data.readUnsignedShortLE());
                data.skipBytes(25);
                assertTrue(data.readBoolean());
                int tags = BedrockBinary.readUnsignedVarInt(data);
                for (int j = 0; j < tags; j++) {
                    int index = data.readUnsignedShortLE();
                    assertTrue(index >= size && index < size + 4);
                }
                assertFalse(data.readBoolean());
            }
            assertEquals(size + 4, BedrockBinary.readUnsignedVarInt(data));
            for (int i = 0; i < size; i++) {
                String name = BedrockBinary.readString(data, 128);
                assertTrue(name.startsWith("minecraft:"));
                String field = switch (name) {
                    case "minecraft:hell" -> "NETHER";
                    case "minecraft:the_end" -> "END";
                    case "minecraft:extreme_hills" -> "MOUNTAINS";
                    default -> name.substring(10).toUpperCase(Locale.ROOT);
                };
                assertTrue(seen.add(VanillaBiomeIds.class.getField(field).getInt(null)), name);
            }
            assertEquals(VanillaBiomeIds.class.getFields().length, size);
            for (String tag : new String[]{"overworld", "frozen", "nether", "the_end"}) {
                assertEquals(tag, BedrockBinary.readString(data, 64));
            }
            assertFalse(data.isReadable());
        } finally {
            data.release();
        }
    }
}
