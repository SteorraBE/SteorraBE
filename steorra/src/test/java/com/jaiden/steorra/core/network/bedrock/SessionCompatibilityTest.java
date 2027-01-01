package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.item.NativeItemRegistry;
import com.jaiden.steorra.core.network.NetworkPolicy;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SessionCompatibilityTest {
    @Test
    void protocolFixtureMatchesAdvertisedBuild() {
        assertEquals(2259, BedrockProtocol.PROTOCOL_VERSION);
        assertEquals("1.26.70", BedrockProtocol.MINECRAFT_VERSION);
        assertThrows(IllegalArgumentException.class, () -> new NetworkPolicy(Map.of("protocol", 2260)));
    }

    @ParameterizedTest
    @ValueSource(ints = {2258, 2260})
    void rejectsUnsupportedSettingsBeforeLogin(int protocol) {
        var transport = new BedrockSessionTest.Transport();
        var session = new BedrockSession(transport);
        try {
            session.handleBatch(BedrockSessionTest.settings(protocol));
            session.handleBatch(BedrockSessionTest.settings(2259));
            assertEquals(1, transport.sent.size());
            byte status = (byte) (protocol < 2259 ? 1 : 2);
            assertArrayEquals(new byte[]{5, 2, 0, 0, 0, status}, transport.sent.getFirst());
            transport.drain();
            assertTrue(transport.isClosed());
            assertEquals(BedrockSession.State.AWAITING_NETWORK_SETTINGS, session.state());
        } finally {
            session.close();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {2258, 2260})
    void checksProtocolAgainAtLogin(int protocol) {
        var transport = new BedrockSessionTest.Transport();
        var session = new BedrockSession(transport);
        var login = Unpooled.buffer();
        try {
            session.handleBatch(BedrockSessionTest.settings(2259));
            login.writeByte(255).writeByte(17).writeByte(1).writeInt(protocol).writeByte(11);
            login.writeIntLE(2).writeByte(123).writeByte(125).writeIntLE(1).writeByte(120);
            session.handleBatch(io.netty.buffer.ByteBufUtil.getBytes(login));
            byte status = (byte) (protocol < 2259 ? 1 : 2);
            assertArrayEquals(new byte[]{-1, 5, 2, 0, 0, 0, status}, transport.sent.getLast());
            transport.drain();
            assertTrue(transport.isClosed());
            assertEquals(BedrockSession.State.AWAITING_LOGIN, session.state());
        } finally {
            login.release();
            session.close();
        }
    }

    @Test
    void packRequestsMatchExactlyOneAdvertisedPack() {
        var pack = new NativeItemPack(new NativeItemRegistry());
        var id = pack.id().toString();
        var versioned = id + "_" + pack.version();
        assertEquals(id, pack.dataInfo(List.of(id)).packId());
        assertEquals(versioned, pack.dataInfo(List.of(versioned)).packId());
        assertEquals(pack.sha256(), pack.dataInfo(List.of(id)).sha256());
        assertFalse(pack.matches(id + "_0.0.0"));
        assertThrows(IllegalArgumentException.class, () -> pack.dataInfo(List.of(id + "extra")));
        assertThrows(IllegalArgumentException.class, () -> pack.dataInfo(List.of("other", id)));
        assertThrows(IllegalArgumentException.class, () -> pack.dataInfo(List.of()));
    }

    @Test
    void boundedGroupsPreserveOrderAndCompressOnlyWhenUseful() {
        var first = new com.jaiden.steorra.core.network.bedrock.packet.SetCommandsEnabledPacket(true);
        var second = new com.jaiden.steorra.core.network.bedrock.packet.SetDifficultyPacket(2);
        var batch = BedrockBatch.encodeGroup(List.of(first, second));
        assertEquals(BedrockProtocol.COMPRESSION_HEADER_NONE, Byte.toUnsignedInt(batch[0]));
        var expected = new java.io.ByteArrayOutputStream();
        expected.writeBytes(BedrockBatch.encode(first, false));
        expected.writeBytes(BedrockBatch.encode(second, false));
        assertArrayEquals(expected.toByteArray(), Arrays.copyOfRange(batch, 1, batch.length));
        var text = com.jaiden.steorra.core.network.bedrock.packet.TextPacket.raw("terrain".repeat(100));
        var encoded = BedrockBatch.encodeGroup(java.util.Collections.nCopies(16, text));
        assertEquals(BedrockProtocol.COMPRESSION_HEADER_ZLIB, encoded[0]);
        assertTrue(encoded.length < BedrockBatch.encode(text, false).length);
        assertThrows(IllegalArgumentException.class, () -> BedrockBatch.encodeGroup(List.of()));
        assertThrows(IllegalArgumentException.class, () -> BedrockBatch.encodeGroup(java.util.Collections.nCopies(17, text)));
    }

    @Test
    void rawDeflateHonoursDecodedLimitAndRejectsIncompleteFrames() {
        var payload = new byte[16 * 1024 * 1024];
        var compressed = BedrockCompression.compressZlib(payload);
        assertArrayEquals(payload, BedrockCompression.decompressZlib(compressed));
        assertThrows(IllegalArgumentException.class, () ->
                BedrockCompression.decompressZlib(Arrays.copyOf(compressed, compressed.length - 1)));
        assertThrows(IllegalArgumentException.class, () ->
                BedrockCompression.decompressZlib(Arrays.copyOf(compressed, compressed.length + 1)));
        var oversized = BedrockCompression.compressZlib(new byte[payload.length + 1]);
        assertThrows(IllegalArgumentException.class, () -> BedrockCompression.decompressZlib(oversized));
    }
}
