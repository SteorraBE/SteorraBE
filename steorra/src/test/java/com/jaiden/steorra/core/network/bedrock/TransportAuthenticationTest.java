package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.auth.LoginFixture;
import com.jaiden.steorra.core.network.bedrock.packet.LoginPacket;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TransportAuthenticationTest {
    private static LoginFixture fixture;

    @BeforeAll
    static void setup() throws Exception {
        fixture = new LoginFixture();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void bothTransportsRequireValidIdentityAndProof(boolean bound) throws Exception {
        for (var packet : List.of(fixture.online("RS256", Map.of()), fixture.certificate(false))) {
            var transport = new Transport(bound);
            var session = login(transport, packet);
            assertFalse(transport.closed);
            assertEquals(fixture.clientKey(), session.identity().identityPublicKey());
            if (bound) {
                assertEquals(fixture.clientKey(), transport.boundKey);
            } else {
                assertEquals(BedrockSession.State.AWAITING_CLIENT_HANDSHAKE, session.state());
                assertNull(transport.boundKey);
                session.handleBatch(fixture.handshakeReply(handshake(transport.sent.getLast())));
            }
            assertEquals(BedrockSession.State.RESOURCE_PACKS, session.state());
            session.close();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void bothTransportsRejectInvalidCredentialsBeforeBinding(boolean bound) throws Exception {
        for (var packet : List.of(fixture.online("RS512", Map.of()), fixture.certificate(true))) {
            var transport = new Transport(bound);
            var session = login(transport, packet);
            assertTrue(transport.closed);
            assertNull(transport.boundKey);
            assertNull(session.identity());
            assertEquals(1, transport.sent.size());
            session.close();
        }
    }

    @Test
    void transportMismatchPreventsAdmission() throws Exception {
        var transport = new Transport(true);
        transport.rejectBinding = true;
        var session = login(transport, fixture.online("RS256", Map.of()));
        assertEquals(fixture.clientKey(), transport.boundKey);
        assertTrue(transport.closed);
        assertNull(session.identity());
        assertEquals(1, transport.sent.size());
        session.close();
    }

    private static BedrockSession login(Transport transport, LoginPacket packet) throws Exception {
        var session = new BedrockSession(transport, fixture.service);
        int protocol = packet.protocolVersion();
        session.handleBatch(new byte[]{6, (byte) BedrockProtocol.REQUEST_NETWORK_SETTINGS_PACKET, 1,
                (byte) (protocol >>> 24), (byte) (protocol >>> 16), (byte) (protocol >>> 8), (byte) protocol});
        ByteBuf request = Unpooled.buffer();
        ByteBuf batch = Unpooled.buffer();
        ByteBuf payload = Unpooled.buffer();
        try {
            for (var part : List.of(packet.authInfoJson(), packet.clientDataJwt())) {
                var bytes = part.getBytes(StandardCharsets.UTF_8);
                request.writeIntLE(bytes.length).writeBytes(bytes);
            }
            payload.writeByte(BedrockProtocol.LOGIN_PACKET).writeInt(protocol);
            BedrockBinary.writeUnsignedVarInt(payload, request.readableBytes());
            payload.writeBytes(request);
            batch.writeByte(BedrockProtocol.COMPRESSION_HEADER_NONE);
            BedrockBinary.writeUnsignedVarInt(batch, payload.readableBytes());
            batch.writeBytes(payload);
            session.handleBatch(io.netty.buffer.ByteBufUtil.getBytes(batch));
        } finally {
            request.release();
            payload.release();
            batch.release();
        }
        Runnable callback = transport.tasks.poll(5, TimeUnit.SECONDS);
        assertNotNull(callback);
        callback.run();
        return session;
    }

    private static String handshake(byte[] batch) {
        byte[] body = Arrays.copyOfRange(batch, 1, batch.length);
        if (batch[0] == BedrockProtocol.COMPRESSION_HEADER_ZLIB) body = BedrockCompression.decompressZlib(body);
        var packet = Unpooled.wrappedBuffer(body);
        try {
            int size = BedrockBinary.readUnsignedVarInt(packet);
            assertEquals(size, packet.readableBytes());
            assertEquals(BedrockProtocol.SERVER_TO_CLIENT_HANDSHAKE_PACKET, BedrockBinary.readUnsignedVarInt(packet));
            return BedrockBinary.readString(packet, 8192);
        } finally {
            packet.release();
        }
    }

    private static final class Transport implements BedrockTransport {
        private final boolean bound;
        private final LinkedBlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
        private final List<byte[]> sent = new ArrayList<>();
        private boolean closed;
        private boolean rejectBinding;
        private PublicKey boundKey;

        Transport(boolean bound) { this.bound = bound; }

        @Override public void execute(Runnable task) { tasks.add(task); }
        @Override public boolean isClosed() { return closed; }
        @Override public void close(String reason) { closed = true; }
        @Override public void sendBatch(byte[] batch) { sent.add(batch); }
        @Override public InetSocketAddress remoteAddress() { return new InetSocketAddress("127.0.0.1", 19132); }
        @Override public boolean bindsLoginIdentity() { return bound; }
        @Override public void bindLoginIdentity(PublicKey key) {
            boundKey = key;
            if (rejectBinding) throw new IllegalArgumentException("Unexpected client key");
        }
    }
}
