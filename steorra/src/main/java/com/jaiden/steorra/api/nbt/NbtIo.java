package com.jaiden.steorra.api.nbt;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class NbtIo {
    public static final int DEFAULT_MAX_DEPTH = 64;
    public static final int DEFAULT_MAX_COLLECTION_LENGTH = 1_048_576;
    public static final int DEFAULT_MAX_STRING_BYTES = 1_048_576;
    public static final long DEFAULT_MAX_BYTES = 64L * 1024L * 1024L;

    private NbtIo() {}

    public static byte[] write(NbtDocument document, NbtFormat format) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(format, "format");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            write(output, document, format);
        } catch (IOException exception) {
            throw new IllegalStateException("Unexpected in-memory NBT write failure", exception);
        }
        return output.toByteArray();
    }

    public static byte[] writeUnnamed(NbtTag root, NbtFormat format) {
        return write(NbtDocument.unnamed(root), format);
    }

    public static void write(OutputStream output, NbtDocument document, NbtFormat format) throws IOException {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(format, "format");
        BinaryOutput out = new BinaryOutput(output, format);
        writeDocument(out, document, 0);
    }

    public static byte[] writeGzip(NbtDocument document, NbtFormat format) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            write(gzip, document, format);
        } catch (IOException exception) {
            throw new IllegalStateException("Unexpected in-memory gzip NBT write failure", exception);
        }
        return bytes.toByteArray();
    }

    public static NbtDocument read(byte[] data, NbtFormat format) {
        Objects.requireNonNull(data, "data");
        try (ByteArrayInputStream input = new ByteArrayInputStream(data)) {
            NbtDocument document = read(input, format, Math.max(data.length, 1L));
            if (input.available() != 0) {
                throw new IllegalArgumentException("Trailing bytes after root NBT document: " + input.available());
            }
            return document;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid NBT", exception);
        }
    }

    public static List<NbtDocument> readAll(byte[] data, NbtFormat format) {
        Objects.requireNonNull(data, "data");
        try (ByteArrayInputStream input = new ByteArrayInputStream(data)) {
            return readAll(input, format, Math.max(data.length, 1L));
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid NBT stream", exception);
        }
    }

    public static NbtDocument readGzip(byte[] data, NbtFormat format) {
        Objects.requireNonNull(data, "data");
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(data))) {
            return read(gzip, format, DEFAULT_MAX_BYTES);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid gzip NBT", exception);
        }
    }

    public static NbtDocument read(InputStream input, NbtFormat format, long maxBytes) throws IOException {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(format, "format");
        BinaryInput in = new BinaryInput(input, format, maxBytes);
        int typeId = in.readUnsignedByte();
        if (typeId == NbtType.END.id()) {
            throw new IllegalArgumentException("TAG_End cannot be an NBT document root");
        }
        return readDocumentAfterType(in, NbtType.fromId(typeId));
    }

    public static List<NbtDocument> readAll(InputStream input, NbtFormat format, long maxBytes) throws IOException {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(format, "format");
        BinaryInput in = new BinaryInput(input, format, maxBytes);
        List<NbtDocument> documents = new ArrayList<>();
        while (true) {
            int typeId = in.tryReadUnsignedByte();
            if (typeId < 0) {
                return List.copyOf(documents);
            }
            if (typeId == NbtType.END.id()) {
                throw new IllegalArgumentException("TAG_End cannot be an NBT document root");
            }
            documents.add(readDocumentAfterType(in, NbtType.fromId(typeId)));
        }
    }

    private static NbtDocument readDocumentAfterType(BinaryInput in, NbtType type) throws IOException {
        String name = in.readString();
        NbtTag root = readPayload(in, type, 0);
        return new NbtDocument(name, root);
    }

    private static void writeDocument(BinaryOutput out, NbtDocument document, int depth) throws IOException {
        out.writeByte(document.root().type().id());
        out.writeString(document.name());
        writePayload(out, document.root(), depth);
    }

    private static NbtTag readPayload(BinaryInput in, NbtType type, int depth) throws IOException {
        checkDepth(depth);
        return switch (type) {
            case END -> throw new IllegalArgumentException("TAG_End has no payload");
            case BYTE -> new ByteTag(in.readByte());
            case SHORT -> new ShortTag(in.readShort());
            case INT -> new IntTag(in.readInt());
            case LONG -> new LongTag(in.readLong());
            case FLOAT -> new FloatTag(in.readFloat());
            case DOUBLE -> new DoubleTag(in.readDouble());
            case BYTE_ARRAY -> {
                int length = in.readLength();
                yield new ByteArrayTag(in.readBytes(length));
            }
            case STRING -> new StringTag(in.readString());
            case LIST -> {
                NbtType elementType = NbtType.fromId(in.readUnsignedByte());
                int length = in.readLength();
                if (elementType == NbtType.END && length != 0) {
                    throw new IllegalArgumentException("Non-empty NBT list cannot use TAG_End element type");
                }
                List<NbtTag> elements = new ArrayList<>(length);
                for (int i = 0; i < length; i++) {
                    elements.add(readPayload(in, elementType, depth + 1));
                }
                yield new ListTag(elementType, elements);
            }
            case COMPOUND -> {
                Map<String, NbtTag> entries = new LinkedHashMap<>();
                while (true) {
                    NbtType childType = NbtType.fromId(in.readUnsignedByte());
                    if (childType == NbtType.END) {
                        break;
                    }
                    if (entries.size() >= DEFAULT_MAX_COLLECTION_LENGTH) {
                        throw new IllegalArgumentException("NBT compound exceeds entry limit");
                    }
                    String name = in.readString();
                    if (entries.put(name, readPayload(in, childType, depth + 1)) != null) {
                        throw new IllegalArgumentException("Duplicate NBT compound key '" + name + "'");
                    }
                }
                yield new CompoundTag(entries);
            }
            case INT_ARRAY -> {
                int length = in.readLength();
                int[] values = new int[length];
                for (int i = 0; i < length; i++) values[i] = in.readInt();
                yield new IntArrayTag(values);
            }
            case LONG_ARRAY -> {
                int length = in.readLength();
                long[] values = new long[length];
                for (int i = 0; i < length; i++) values[i] = in.readLong();
                yield new LongArrayTag(values);
            }
        };
    }

    private static void writePayload(BinaryOutput out, NbtTag tag, int depth) throws IOException {
        checkDepth(depth);
        switch (tag) {
            case ByteTag value -> out.writeByte(value.value());
            case ShortTag value -> out.writeShort(value.value());
            case IntTag value -> out.writeInt(value.value());
            case LongTag value -> out.writeLong(value.value());
            case FloatTag value -> out.writeFloat(value.value());
            case DoubleTag value -> out.writeDouble(value.value());
            case ByteArrayTag value -> {
                byte[] bytes = value.value();
                out.writeLength(bytes.length);
                out.writeBytes(bytes);
            }
            case StringTag value -> out.writeString(value.value());
            case ListTag value -> {
                out.writeByte(value.elementType().id());
                out.writeLength(value.size());
                for (NbtTag element : value.value()) writePayload(out, element, depth + 1);
            }
            case CompoundTag value -> {
                for (Map.Entry<String, NbtTag> entry : value.value().entrySet()) {
                    out.writeByte(entry.getValue().type().id());
                    out.writeString(entry.getKey());
                    writePayload(out, entry.getValue(), depth + 1);
                }
                out.writeByte(NbtType.END.id());
            }
            case IntArrayTag value -> {
                int[] values = value.value();
                out.writeLength(values.length);
                for (int item : values) out.writeInt(item);
            }
            case LongArrayTag value -> {
                long[] values = value.value();
                out.writeLength(values.length);
                for (long item : values) out.writeLong(item);
            }
        }
    }

    private static void checkDepth(int depth) {
        if (depth > DEFAULT_MAX_DEPTH) {
            throw new IllegalArgumentException("NBT exceeds maximum depth of " + DEFAULT_MAX_DEPTH);
        }
    }

    private static final class BinaryInput {
        private final InputStream input;
        private final NbtFormat format;
        private final long maxBytes;
        private long bytesRead;

        BinaryInput(InputStream input, NbtFormat format, long maxBytes) {
            if (maxBytes <= 0) throw new IllegalArgumentException("maxBytes must be positive");
            this.input = input;
            this.format = format;
            this.maxBytes = maxBytes;
        }

        int tryReadUnsignedByte() throws IOException {
            int value = input.read();
            if (value < 0) return -1;
            consumed(1);
            return value;
        }

        int readUnsignedByte() throws IOException {
            int value = tryReadUnsignedByte();
            if (value < 0) throw new EOFException("Unexpected end of NBT stream");
            return value;
        }

        byte readByte() throws IOException { return (byte) readUnsignedByte(); }

        short readShort() throws IOException {
            int a = readUnsignedByte();
            int b = readUnsignedByte();
            int bits = format == NbtFormat.BIG_ENDIAN ? (a << 8) | b : a | (b << 8);
            return (short) bits;
        }

        int readInt() throws IOException {
            if (format == NbtFormat.NETWORK) return readVarInt();
            int a = readUnsignedByte(), b = readUnsignedByte(), c = readUnsignedByte(), d = readUnsignedByte();
            return format == NbtFormat.BIG_ENDIAN
                    ? (a << 24) | (b << 16) | (c << 8) | d
                    : a | (b << 8) | (c << 16) | (d << 24);
        }

        long readLong() throws IOException {
            if (format == NbtFormat.NETWORK) return readVarLong();
            long result = 0L;
            if (format == NbtFormat.BIG_ENDIAN) {
                for (int i = 0; i < Long.BYTES; i++) result = (result << 8) | readUnsignedByte();
            } else {
                for (int i = 0; i < Long.BYTES; i++) result |= (long) readUnsignedByte() << (8 * i);
            }
            return result;
        }

        float readFloat() throws IOException { return Float.intBitsToFloat(readFixedInt()); }
        double readDouble() throws IOException { return Double.longBitsToDouble(readFixedLong()); }

        int readFixedInt() throws IOException {
            int a = readUnsignedByte(), b = readUnsignedByte(), c = readUnsignedByte(), d = readUnsignedByte();
            return format == NbtFormat.BIG_ENDIAN
                    ? (a << 24) | (b << 16) | (c << 8) | d
                    : a | (b << 8) | (c << 16) | (d << 24);
        }

        long readFixedLong() throws IOException {
            long result = 0L;
            if (format == NbtFormat.BIG_ENDIAN) {
                for (int i = 0; i < Long.BYTES; i++) result = (result << 8) | readUnsignedByte();
            } else {
                for (int i = 0; i < Long.BYTES; i++) result |= (long) readUnsignedByte() << (8 * i);
            }
            return result;
        }

        String readString() throws IOException {
            int length;
            if (format == NbtFormat.NETWORK) {
                length = readUnsignedVarInt();
            } else {
                int a = readUnsignedByte(), b = readUnsignedByte();
                length = format == NbtFormat.BIG_ENDIAN ? (a << 8) | b : a | (b << 8);
            }
            if (length < 0 || length > DEFAULT_MAX_STRING_BYTES) {
                throw new IllegalArgumentException("Invalid NBT string length " + length);
            }
            return new String(readBytes(length), StandardCharsets.UTF_8);
        }

        int readLength() throws IOException {
            int length = readInt();
            if (length < 0 || length > DEFAULT_MAX_COLLECTION_LENGTH) {
                throw new IllegalArgumentException("Invalid NBT collection length " + length);
            }
            return length;
        }

        byte[] readBytes(int length) throws IOException {
            if (length < 0) throw new IllegalArgumentException("Negative read length");
            consumed(length);
            byte[] data = input.readNBytes(length);
            if (data.length != length) throw new EOFException("Unexpected end of NBT stream");
            return data;
        }

        int readUnsignedVarInt() throws IOException {
            int value = 0;
            for (int position = 0; position < 35; position += 7) {
                int current = readUnsignedByte();
                value |= (current & 0x7F) << position;
                if ((current & 0x80) == 0) return value;
            }
            throw new IllegalArgumentException("NBT unsigned VarInt is too large");
        }

        int readVarInt() throws IOException {
            int raw = readUnsignedVarInt();
            return (raw >>> 1) ^ -(raw & 1);
        }

        long readUnsignedVarLong() throws IOException {
            long value = 0L;
            for (int position = 0; position < 70; position += 7) {
                int current = readUnsignedByte();
                value |= (long) (current & 0x7F) << position;
                if ((current & 0x80) == 0) return value;
            }
            throw new IllegalArgumentException("NBT unsigned VarLong is too large");
        }

        long readVarLong() throws IOException {
            long raw = readUnsignedVarLong();
            return (raw >>> 1) ^ -(raw & 1L);
        }

        void consumed(long count) {
            if (count < 0 || bytesRead > maxBytes - count) {
                throw new IllegalArgumentException("NBT exceeds maximum input size of " + maxBytes + " bytes");
            }
            bytesRead += count;
        }
    }

    private static final class BinaryOutput {
        private final OutputStream output;
        private final NbtFormat format;

        BinaryOutput(OutputStream output, NbtFormat format) {
            this.output = output;
            this.format = format;
        }

        void writeByte(int value) throws IOException { output.write(value & 0xFF); }

        void writeShort(short value) throws IOException {
            if (format == NbtFormat.BIG_ENDIAN) {
                writeByte(value >>> 8); writeByte(value);
            } else {
                writeByte(value); writeByte(value >>> 8);
            }
        }

        void writeInt(int value) throws IOException {
            if (format == NbtFormat.NETWORK) { writeVarInt(value); return; }
            writeFixedInt(value);
        }

        void writeLong(long value) throws IOException {
            if (format == NbtFormat.NETWORK) { writeVarLong(value); return; }
            writeFixedLong(value);
        }

        void writeFloat(float value) throws IOException { writeFixedInt(Float.floatToRawIntBits(value)); }
        void writeDouble(double value) throws IOException { writeFixedLong(Double.doubleToRawLongBits(value)); }

        void writeFixedInt(int value) throws IOException {
            if (format == NbtFormat.BIG_ENDIAN) {
                writeByte(value >>> 24); writeByte(value >>> 16); writeByte(value >>> 8); writeByte(value);
            } else {
                writeByte(value); writeByte(value >>> 8); writeByte(value >>> 16); writeByte(value >>> 24);
            }
        }

        void writeFixedLong(long value) throws IOException {
            if (format == NbtFormat.BIG_ENDIAN) {
                for (int i = 7; i >= 0; i--) writeByte((int) (value >>> (8 * i)));
            } else {
                for (int i = 0; i < 8; i++) writeByte((int) (value >>> (8 * i)));
            }
        }

        void writeString(String value) throws IOException {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > DEFAULT_MAX_STRING_BYTES) throw new IllegalArgumentException("NBT string is too large");
            if (format == NbtFormat.NETWORK) {
                writeUnsignedVarInt(bytes.length);
            } else {
                if (bytes.length > 0xFFFF) throw new IllegalArgumentException("Standard NBT string exceeds 65535 UTF-8 bytes");
                if (format == NbtFormat.BIG_ENDIAN) {
                    writeByte(bytes.length >>> 8); writeByte(bytes.length);
                } else {
                    writeByte(bytes.length); writeByte(bytes.length >>> 8);
                }
            }
            writeBytes(bytes);
        }

        void writeLength(int length) throws IOException {
            if (length < 0 || length > DEFAULT_MAX_COLLECTION_LENGTH) throw new IllegalArgumentException("Invalid NBT collection length " + length);
            writeInt(length);
        }

        void writeBytes(byte[] bytes) throws IOException { output.write(bytes); }

        void writeUnsignedVarInt(int value) throws IOException {
            long remaining = Integer.toUnsignedLong(value);
            do {
                int current = (int) (remaining & 0x7F);
                remaining >>>= 7;
                if (remaining != 0) current |= 0x80;
                writeByte(current);
            } while (remaining != 0);
        }

        void writeVarInt(int value) throws IOException { writeUnsignedVarInt((value << 1) ^ (value >> 31)); }

        void writeUnsignedVarLong(long value) throws IOException {
            long remaining = value;
            do {
                int current = (int) (remaining & 0x7F);
                remaining >>>= 7;
                if (remaining != 0) current |= 0x80;
                writeByte(current);
            } while (remaining != 0);
        }

        void writeVarLong(long value) throws IOException { writeUnsignedVarLong((value << 1) ^ (value >> 63)); }
    }
}
