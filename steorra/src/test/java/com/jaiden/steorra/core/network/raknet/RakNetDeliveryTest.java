package com.jaiden.steorra.core.network.raknet;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.socket.DatagramPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.InetSocketAddress;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RakNetDeliveryTest {
    private final EmbeddedChannel channel = new EmbeddedChannel(new ChannelInboundHandlerAdapter());

    private RakNetSession session(String host, int mtu) {
        return new RakNetSession(channel.pipeline().firstContext(), new InetSocketAddress(host, 19132), mtu, 1);
    }

    @AfterEach void release() { channel.finishAndReleaseAll(); }

    private byte[] next() {
        DatagramPacket packet = channel.readOutbound();
        assertNotNull(packet);
        try { return ByteBufUtil.getBytes(packet.content()); }
        finally { packet.release(); }
    }

    private void acknowledge(RakNetSession session, int sequence, boolean negative) {
        var ack = Unpooled.buffer();
        try {
            ack.writeShort(1).writeBoolean(true);
            RakNetCodec.writeUnsignedTriadLE(ack, sequence);
            session.handleAcknowledgement(ack, negative);
        } finally { ack.release(); }
    }

    @ParameterizedTest
    @CsvSource({"127.0.0.1,576,28", "127.0.0.1,1492,28", "::1,1200,48"})
    void packsOrderedBatchesWithinMtu(String host, int mtu, int overhead) {
        var session = session(host, mtu);
        int perDatagram = (mtu - overhead - 4) / 43;
        for (int i = 0; i < 100; i++) {
            var body = new byte[32];
            body[0] = (byte) i;
            session.sendBatch(body);
        }
        channel.runPendingTasks();
        int index = 0, count = 0;
        while (index < 100) {
            var buf = Unpooled.wrappedBuffer(next());
            try {
                assertTrue(buf.readableBytes() + overhead <= mtu);
                assertEquals(0x80, buf.readUnsignedByte());
                assertEquals(count++, RakNetCodec.readUnsignedTriadLE(buf));
                while (buf.isReadable()) {
                    assertEquals(0x60, buf.readUnsignedByte());
                    assertEquals(33 * 8, buf.readUnsignedShort());
                    assertEquals(index, RakNetCodec.readUnsignedTriadLE(buf));
                    assertEquals(index, RakNetCodec.readUnsignedTriadLE(buf));
                    assertEquals(0, buf.readUnsignedByte());
                    assertEquals(0xfe, buf.readUnsignedByte());
                    assertEquals(index++, buf.readUnsignedByte());
                    buf.skipBytes(31);
                }
            } finally { buf.release(); }
        }
        assertEquals(Math.ceilDiv(100, perDatagram), count);
        assertTrue(channel.outboundMessages().isEmpty());
    }

    @Test void repeatedLossReportsRetryOnceAndTimeoutStillWorks() {
        var session = session("127.0.0.1", 1200);
        session.sendBatch(new byte[]{1});
        session.sendBatch(new byte[]{2});
        channel.runPendingTasks();
        var first = next();
        for (int i = 0; i < 50; i++) acknowledge(session, 0, true);
        assertArrayEquals(first, next());
        assertTrue(channel.outboundMessages().isEmpty());
        session.tick(System.currentTimeMillis() + 700);
        assertArrayEquals(first, next());
        acknowledge(session, 0, false);
        session.tick(System.currentTimeMillis() + 1500);
        assertTrue(channel.outboundMessages().isEmpty());
        assertFalse(session.isClosed());
    }

    @Test void reliableWindowResumesAfterAcknowledgement() {
        var session = session("127.0.0.1", 576);
        for (int i = 0; i < 513; i++) session.sendReliableOrdered(new byte[534]);
        assertFalse(session.canSendChunks());
        assertEquals(512, channel.outboundMessages().size());
        acknowledge(session, 0, false);
        assertEquals(513, channel.outboundMessages().size());
        assertFalse(session.canSendChunks());
        acknowledge(session, 1, false);
        assertTrue(session.canSendChunks());
    }

    @Test void sharedChannelKeepsSessionsIndependentThroughBurstLoss() {
        int basePort = 20000;
        var sessions = new RakNetSession[128];
        for (int i = 0; i < sessions.length; i++)
            sessions[i] = new RakNetSession(channel.pipeline().firstContext(),
                    new InetSocketAddress("127.0.0.1", basePort + i), 1492, i);
        channel.pipeline().addLast(new ChannelInboundHandlerAdapter() {
            @Override public void channelWritabilityChanged(ChannelHandlerContext ctx) {
                if (ctx.channel().isWritable()) {
                    for (var session : sessions) session.scheduleDrain();
                }
                ctx.fireChannelWritabilityChanged();
            }
        });
        for (int tick = 0; tick < 20; tick++) {
            for (int i = 0; i < sessions.length; i++) {
                for (int update = 0; update < 32; update++) {
                    var data = new byte[32];
                    data[0] = (byte) i;
                    data[1] = (byte) update;
                    sessions[i].sendBatch(data);
                }
            }
            channel.runPendingTasks();
            assertEquals(sessions.length, channel.outboundMessages().size());
            boolean[] seen = new boolean[sessions.length];
            for (int index = 0; index < sessions.length; index++) {
                DatagramPacket packet = channel.readOutbound();
                try {
                    int id = packet.recipient().getPort() - basePort;
                    assertFalse(seen[id]);
                    seen[id] = true;
                    var data = packet.content().duplicate();
                    data.skipBytes(1);
                    assertEquals(tick, RakNetCodec.readUnsignedTriadLE(data));
                    for (int update = 0; update < 32; update++) {
                        data.skipBytes(3);
                        int expected = tick * 32 + update;
                        assertEquals(expected, RakNetCodec.readUnsignedTriadLE(data));
                        assertEquals(expected, RakNetCodec.readUnsignedTriadLE(data));
                        data.skipBytes(2);
                        assertEquals(id, data.readUnsignedByte());
                        assertEquals(update, data.readUnsignedByte());
                        data.skipBytes(30);
                    }
                    assertFalse(data.isReadable());
                    if ((id + tick) % 16 == 0) acknowledge(sessions[id], tick, true);
                    else acknowledge(sessions[id], tick, false);
                } finally { packet.release(); }
            }
            assertEquals(8, channel.outboundMessages().size());
            while (!channel.outboundMessages().isEmpty()) {
                DatagramPacket retry = channel.readOutbound();
                try {
                    int id = retry.recipient().getPort() - basePort;
                    assertEquals(0, (id + tick) % 16);
                    acknowledge(sessions[id], tick, false);
                } finally { retry.release(); }
            }
        }
        for (var session : sessions) assertTrue(session.canSendChunks());
    }

    @Test void closingDropsQueuedUpdates() {
        var session = session("127.0.0.1", 1200);
        session.sendBatch(new byte[]{1});
        session.close("test complete");
        channel.runPendingTasks();
        assertTrue(channel.outboundMessages().isEmpty());
        assertFalse(session.canSendChunks());
    }

    @Test void fragmentsPreservePayloadAndOrdering() {
        var session = session("127.0.0.1", 576);
        byte[] payload = new byte[4096];
        new Random(31).nextBytes(payload);
        session.sendBatch(payload);
        channel.runPendingTasks();
        var joined = Unpooled.buffer();
        try {
            for (int part = 0; part < 8; part++) {
                var buf = Unpooled.wrappedBuffer(next());
                try {
                    assertTrue(buf.readableBytes() <= 548);
                    buf.skipBytes(4);
                    assertEquals(0x70, buf.readUnsignedByte());
                    int length = buf.readUnsignedShort() / 8;
                    assertEquals(part, RakNetCodec.readUnsignedTriadLE(buf));
                    assertEquals(0, RakNetCodec.readUnsignedTriadLE(buf));
                    assertEquals(0, buf.readUnsignedByte());
                    assertEquals(8, buf.readInt());
                    assertEquals(0, buf.readUnsignedShort());
                    assertEquals(part, buf.readInt());
                    assertEquals(length, buf.readableBytes());
                    joined.writeBytes(buf);
                } finally { buf.release(); }
            }
            assertEquals(0xfe, joined.readUnsignedByte());
            assertArrayEquals(payload, ByteBufUtil.getBytes(joined));
        } finally { joined.release(); }
    }
}
