package com.jaiden.steorra.core.network.bedrock.packet;

import com.jaiden.steorra.core.network.bedrock.BedrockBinary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SkinPolicyTest {
    @TempDir Path dir;

    private SkinPolicy policy() throws Exception {
        var file = dir.resolve("approved.json");
        Files.writeString(file, """
                {"models":[{"description":{"identifier":"geometry.test"},"bones":[{"name":"head"}]}],
                "pieces":[{"id":"hair","pack":"12345678-1234-1234-1234-123456789abc","type":14}]}
                """);
        return SkinPolicy.load(file);
    }

    private Map<String, Object> skin() {
        var data = new HashMap<String, Object>();
        var pixels = new byte[16384];
        Arrays.fill(pixels, (byte) 255);
        data.put("SkinImageWidth", 64);
        data.put("SkinImageHeight", 64);
        data.put("SkinData", Base64.getEncoder().encodeToString(pixels));
        data.put("SkinResourcePatch", Base64.getEncoder().encodeToString(
                "{\"geometry\":{\"default\":\"geometry.test\"}}".getBytes(StandardCharsets.UTF_8)));
        data.put("SkinGeometryData", Base64.getEncoder().encodeToString("injected".getBytes(StandardCharsets.UTF_8)));
        data.put("CapeImageWidth", 64);
        data.put("CapeImageHeight", 32);
        data.put("CapeData", Base64.getEncoder().encodeToString(new byte[8192]));
        return data;
    }

    @Test
    void loginOnlyUsesServerModelAndValidCape() throws Exception {
        var data = skin();
        var custom = PlayerSkinPacket.Skin.login(data, policy());
        assertTrue(custom.hasCape());
        assertTrue(custom.appearance.geometry().contains("head"));
        assertFalse(custom.appearance.geometry().contains("injected"));
        data.put("CapeImageWidth", 128);
        var normal = PlayerSkinPacket.Skin.login(data, SkinPolicy.load(dir.resolve("missing")));
        assertFalse(normal.hasCape());
        assertEquals("{}", normal.appearance.geometry());
        assertEquals("geometry.humanoid.custom", normal.appearance.model());
    }

    @Test
    void liveChangesRebuildGeometryAndPersonaFromLocalDefinitions() throws Exception {
        var data = skin();
        var policy = policy();
        data.put("PersonaSkin", true);
        data.put("PersonaPieces", List.of(Map.of("PieceId", "hair", "PackId", "fake")));
        var original = PlayerSkinPacket.Skin.login(data, policy);
        assertNotNull(original);
        var buf = BedrockPacketCodec.encode(new PlayerSkinPacket(UUID.randomUUID(), original));
        try {
            BedrockBinary.readUuid(buf);
            BedrockBinary.readString(buf, 1024);
            BedrockBinary.readString(buf, 16384);
            buf.skipBytes(8);
            BedrockBinary.readByteArray(buf, 65536);
            buf.skipBytes(9);
            BedrockBinary.readByteArray(buf, 65536);
            int size = BedrockBinary.readUnsignedVarInt(buf);
            buf.setZero(buf.readerIndex(), size);
            buf.readerIndex(0);
            assertNull(PlayerSkinPacket.read(buf.duplicate(), SkinPolicy.load(dir.resolve("missing"))).skin());
            var restored = PlayerSkinPacket.read(buf, policy).skin();
            assertEquals(original.appearance, restored.appearance);
            assertTrue(restored.hasCape());
            assertEquals(14, restored.appearance.pieces().getFirst().type());
            assertEquals("12345678-1234-1234-1234-123456789abc", restored.appearance.pieces().getFirst().pack().toString());
        } finally {
            buf.release();
        }
        data.put("PersonaPieces", List.of(Map.of("PieceId", "hair"), Map.of("PieceId", "unknown")));
        assertNull(PlayerSkinPacket.Skin.login(data, policy));
    }
}
