package com.jaiden.steorra.core.network.bedrock.registry;

import com.jaiden.steorra.api.block.BlockProperty;
import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.block.BlockType;
import com.jaiden.steorra.api.nbt.NbtFormat;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

public final class CompiledPalette {
    private static final String SOURCE = BedrockVanillaBlockData.RESOURCE_PATH;
    private static final String RESOURCE = SOURCE + ".v1.bin";

    private CompiledPalette() {}

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args[0]);
        byte[] nbt = Files.readAllBytes(root.resolve(SOURCE.substring(1)));
        var palette = BedrockBlockPaletteLoader.load(nbt, NbtFormat.NETWORK);
        var registry = palette.blockStates();
        try (var out = new DataOutputStream(new BufferedOutputStream(
                Files.newOutputStream(root.resolve(RESOURCE.substring(1)))))) {
            out.writeInt(registry.typeCount());
            out.writeInt(registry.stateCount());
            for (BlockType type : registry.types()) {
                out.writeUTF(type.identifier());
                out.writeInt(type.properties().size());
                for (var property : type.properties()) writeProperty(out, property);
                out.writeInt(type.states().size());
                for (var state : type.states()) {
                    for (var property : type.properties()) {
                        out.writeInt(property.allowedValues().indexOf(state.get(property.name())));
                    }
                    out.writeInt(palette.runtimeIds().runtimeId(state));
                }
            }
        }
    }

    private static void writeProperty(DataOutputStream out, BlockProperty<?> property) throws IOException {
        out.writeUTF(property.name());
        if (property.valueType() == Boolean.class) {
            out.writeByte('B');
            out.writeBoolean((Boolean) property.defaultValue());
            return;
        }
        boolean integer = property.valueType() == Integer.class;
        out.writeByte(integer ? 'I' : 'S');
        var values = property.allowedValues();
        out.writeInt(values.size());
        out.writeInt(values.indexOf(property.defaultValue()));
        for (Object value : values) {
            if (integer) out.writeInt((Integer) value);
            else out.writeUTF((String) value);
        }
    }

    private static int count(DataInputStream in, int min, int max) throws IOException {
        int value = in.readInt();
        if (value < min || value > max) throw new IOException("Invalid palette count: " + value);
        return value;
    }

    private static BlockProperty<?> readProperty(DataInputStream in) throws IOException {
        String name = in.readUTF();
        int kind = in.readUnsignedByte();
        if (kind == 'B') return BlockProperty.bool(name, in.readBoolean());
        int size = count(in, 1, 65536);
        int index = in.readInt();
        if (kind == 'I') {
            int[] values = new int[size];
            for (int i = 0; i < size; i++) values[i] = in.readInt();
            return BlockProperty.integer(name, values[index], values);
        }
        if (kind != 'S') throw new IOException("Invalid property kind");
        String[] values = new String[size];
        for (int i = 0; i < size; i++) values[i] = in.readUTF();
        return BlockProperty.string(name, values[index], values);
    }

    static BedrockVanillaBlockData.LoadedBlockData read() {
        var stream = CompiledPalette.class.getResourceAsStream(RESOURCE);
        if (stream == null) return null;
        try (var in = new DataInputStream(new BufferedInputStream(stream))) {
            int types = count(in, 1, 65536);
            int[] ids = new int[count(in, types, 1_000_000)];
            var registry = new BlockStateRegistry();
            var states = new ArrayList<BlockState>(ids.length);
            int index = 0;
            for (int t = 0; t < types; t++) {
                var builder = BlockType.builder(in.readUTF());
                int properties = count(in, 0, 256);
                for (int p = 0; p < properties; p++) builder.property(readProperty(in));
                int stateCount = count(in, 1, Math.min(ids.length - index, 65536));
                int[][] rows = new int[stateCount][properties];
                for (int[] row : rows) {
                    for (int p = 0; p < properties; p++) row[p] = in.readInt();
                    ids[index++] = in.readInt();
                }
                var type = builder.buildIndexed(rows);
                registry.register(type);
                states.addAll(type.states());
            }
            if (index != ids.length || in.read() != -1) throw new IOException("Palette length mismatch");
            registry.freeze();
            var runtime = new BedrockBlockRuntimeRegistry(states, ids);
            return new BedrockVanillaBlockData.LoadedBlockData(registry, runtime, true, ids.length);
        } catch (IOException | RuntimeException e) {
            System.err.println("[WARN] Cannot read compiled Bedrock palette, loading NBT instead: " + e);
            return null;
        }
    }
}
