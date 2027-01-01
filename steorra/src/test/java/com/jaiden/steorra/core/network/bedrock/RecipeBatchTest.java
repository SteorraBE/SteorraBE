package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockVanillaBlockData;
import com.jaiden.steorra.core.world.MemoryWorldProvider;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Locale;

import static com.jaiden.steorra.core.network.bedrock.BedrockBinary.*;
import static org.junit.jupiter.api.Assertions.*;

class RecipeBatchTest {
    @Test
    void extensionRecipesInvalidateLoginPagesAndReleaseTheirIds() throws Exception {
        var previous = BedrockItems.networkRecipes();
        loginPagesPreserveEveryRecipeAndClearOnlyOnce();
        var registration = com.jaiden.steorra.core.gameplay.CraftingRecipe.register(
                "fixture:compressed", "stone", 1, java.util.List.of("cobblestone", "coal"));
        try {
            assertEquals(previous.size() + 1, BedrockItems.networkRecipes().size());
            loginPagesPreserveEveryRecipeAndClearOnlyOnce();
        } finally {
            registration.close();
        }
        assertEquals(previous, BedrockItems.networkRecipes());
    }

    @Test
    void loginPagesPreserveEveryRecipeAndClearOnlyOnce() {
        var data = BedrockVanillaBlockData.load();
        var settings = WorldSettings.overworld("recipes", 0, 1, new BlockPosition(0, 65, 0));
        try (var world = new World(settings, data.blockStates(), new MemoryWorldProvider(), (ctx, chunk) -> {})) {
            var pages = BedrockItems.craftingBatches(world, data.runtimeIds());
            assertTrue(pages.size() > 1);
            int nextId = 1;
            for (byte[] page : pages) {
                assertTrue(page.length <= 9600);
                byte[] body = Arrays.copyOfRange(page, 1, page.length);
                ByteBuf input = Unpooled.wrappedBuffer(page[0] == 0 ? BedrockCompression.decompressZlib(body) : body);
                try {
                    assertEquals(readUnsignedVarInt(input), input.readableBytes());
                    assertEquals(BedrockProtocol.CRAFTING_DATA_PACKET, readUnsignedVarInt(input));
                    boolean first = nextId == 1;
                    nextId = readRecipes(input, nextId, true);
                    nextId = readRecipes(input, nextId, false);
                    for (int i = 0; i < 9; i++) assertEquals(0, readUnsignedVarInt(input));
                    assertEquals(first, input.readBoolean());
                    assertFalse(input.isReadable());
                } finally {
                    input.release();
                }
            }
            assertEquals(BedrockItems.networkRecipes().size(), nextId - 1);
        }
    }

    private static int readRecipes(ByteBuf in, int nextId, boolean shaped) {
        int count = readUnsignedVarInt(in);
        for (int i = 0; i < count; i++) {
            var expected = BedrockItems.networkRecipes().get(nextId - 1);
            assertEquals(!expected.shapeless(), shaped);
            assertEquals(expected.name().contains(":") ? expected.name()
                    : "steorra:" + expected.name().toLowerCase(Locale.ROOT), readString(in, 256));
            if (shaped) {
                readVarInt(in);
                readVarInt(in);
            }
            for (int n = readUnsignedVarInt(in); n > 0; n--) {
                for (int j = readUnsignedVarInt(in); j > 0; j--) {
                    readString(in, 128);
                    readString(in, 256);
                }
                readVarInt(in);
                readVarInt(in);
            }
            assertEquals(1, readUnsignedVarInt(in));
            assertNotEquals(0, readVarInt(in));
            in.skipBytes(2);
            readUnsignedVarInt(in);
            readVarInt(in);
            in.skipBytes(readUnsignedVarInt(in) + 16);
            assertEquals("crafting_table", readString(in, 64));
            readVarInt(in);
            if (shaped) in.readBoolean();
            assertTrue(in.readBoolean());
            readVarInt(in);
            assertFalse(in.readBoolean());
            assertEquals(nextId++, readUnsignedVarInt(in));
        }
        return nextId;
    }
}
