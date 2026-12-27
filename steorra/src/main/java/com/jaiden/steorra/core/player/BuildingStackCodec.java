package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.item.ItemMetadataCodec;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

public final class BuildingStackCodec {
    private BuildingStackCodec() {}

    public static void write(DataOutput output, BuildingInventory.Stack stack) throws IOException {
        int index = stack.materialIndex();
        if (index >= 254) {
            output.writeByte(254);
            output.writeInt(index);
        } else {
            output.writeByte(index);
        }
        output.writeByte(stack.count());
        output.writeShort(stack.damage());
        byte[] metadata = ItemMetadataCodec.encode(stack.metadata());
        output.writeShort(metadata.length);
        output.write(metadata);
    }

    public static BuildingInventory.Stack read(DataInput input, boolean hasDamage) throws IOException {
        return read(input, hasDamage, false);
    }

    public static BuildingInventory.Stack read(DataInput input, boolean hasDamage, boolean hasMetadata) throws IOException {
        int encoded = input.readUnsignedByte();
        int material = switch (encoded) {
            case 255 -> -1;
            case 254 -> input.readInt();
            default -> encoded;
        };
        int count = input.readUnsignedByte();
        int damage = hasDamage ? input.readUnsignedShort() : 0;
        if (!hasMetadata) return new BuildingInventory.Stack(material, count, damage);
        int length = input.readUnsignedShort();
        if (length > ItemMetadataCodec.MAX_BYTES) throw new IOException("Item metadata is too large");
        byte[] bytes = new byte[length];
        input.readFully(bytes);
        return new BuildingInventory.Stack(material, count, damage, ItemMetadataCodec.decode(bytes));
    }
}
