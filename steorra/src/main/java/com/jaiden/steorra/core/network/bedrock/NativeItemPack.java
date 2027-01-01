package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.item.NativeItemRegistry;
import com.jaiden.steorra.core.network.bedrock.packet.ResourcePackDataInfoPacket;
import java.util.List;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class NativeItemPack implements ResourcePack {
    public int chunkSize() { return CHUNK_SIZE; }
    public static final int CHUNK_SIZE = 8192;
    private final UUID id;
    private final byte[] bytes;
    private final String sha256;

    public NativeItemPack(NativeItemRegistry registry) {
        registry.freeze();
        id = registry.packId();
        try {
            var zipBytes = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(zipBytes)) {
                UUID module = UUID.nameUUIDFromBytes((id + ":module").getBytes(StandardCharsets.UTF_8));
                String manifest = "{\"format_version\":2,\"header\":{\"name\":\"Steorra plugin items\","
                        + "\"description\":\"Generated item placeholders\",\"uuid\":\"" + id
                        + "\",\"version\":[1,0,0],\"min_engine_version\":[1,20,0]},\"modules\":[{"
                        + "\"type\":\"resources\",\"uuid\":\"" + module + "\",\"version\":[1,0,0]}]}";
                add(zip, "manifest.json", manifest.getBytes(StandardCharsets.UTF_8));
                add(zip, "textures/item_texture.json", ("{\"resource_pack_name\":\"steorra_items\","
                        + "\"texture_name\":\"atlas.items\",\"texture_data\":{\"steorra_placeholder\":{"
                        + "\"textures\":\"textures/items/steorra_placeholder\"}}}")
                        .getBytes(StandardCharsets.UTF_8));
                add(zip, "texts/languages.json", "[\"en_US\"]".getBytes(StandardCharsets.UTF_8));
                StringBuilder names = new StringBuilder();
                for (var item : registry.entries()) names.append("item.").append(item.identifier())
                        .append(".name=").append(item.identifier()).append('\n');
                add(zip, "texts/en_US.lang", names.toString().getBytes(StandardCharsets.UTF_8));
                var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++)
                    image.setRGB(x, y, ((x / 4 + y / 4) & 1) == 0 ? 0xFFFF33CC : 0xFF333333);
                var png = new ByteArrayOutputStream();
                ImageIO.write(image, "png", png);
                add(zip, "textures/items/steorra_placeholder.png", png.toByteArray());
            }
            bytes = zipBytes.toByteArray();
            sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Could not generate item resource pack", exception);
        }
    }

    private static void add(ZipOutputStream zip, String name, byte[] contents) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(contents);
        zip.closeEntry();
    }

    public UUID id() { return id; }
    public String version() { return "1.0.0"; }
    public boolean matches(String requested) {
        return id.toString().equalsIgnoreCase(requested) || (id + "_" + version()).equalsIgnoreCase(requested);
    }

    public ResourcePackDataInfoPacket dataInfo(List<String> requested) {
        if (requested.size() != 1 || !matches(requested.getFirst()))
            throw new IllegalArgumentException("Expected the advertised item resource pack");
        return new ResourcePackDataInfoPacket(requested.getFirst(), CHUNK_SIZE, chunkCount(), size(), sha256());
    }

    public int size() { return bytes.length; }
    public int chunkCount() { return (bytes.length + CHUNK_SIZE - 1) / CHUNK_SIZE; }
    public String sha256() { return sha256; }
    public byte[] bytes() { return bytes.clone(); }
    public byte[] chunk(int index) {
        if (index < 0 || index >= chunkCount()) throw new IllegalArgumentException("Invalid pack chunk");
        int start = index * CHUNK_SIZE;
        return Arrays.copyOfRange(bytes, start, Math.min(bytes.length, start + CHUNK_SIZE));
    }
}
