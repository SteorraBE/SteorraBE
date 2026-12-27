package com.jaiden.steorra.api.item;

import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.BuildingStackCodec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public final class ItemSerialization {
    private static final int MAGIC = 0x53495401;
    private ItemSerialization() {}
    public static byte[] encode(Stack stack) {
        try (var bytes = new ByteArrayOutputStream(); var output = new DataOutputStream(bytes)) {
            output.writeInt(MAGIC);
            BuildingStackCodec.write(output, stack);
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not encode item", exception);
        }
    }
    public static Stack decode(byte[] bytes) {
        if (bytes.length > ItemMetadataCodec.MAX_BYTES + 10) throw new IllegalArgumentException("Item is too large");
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (input.readInt() != MAGIC) throw new IllegalArgumentException("Invalid item format");
            Stack stack = BuildingStackCodec.read(input, true, true);
            if (input.available() != 0) throw new IllegalArgumentException("Trailing item data");
            return stack;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not decode item", exception);
        }
    }
}
