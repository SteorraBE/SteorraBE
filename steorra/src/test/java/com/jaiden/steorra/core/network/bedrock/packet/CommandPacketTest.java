package com.jaiden.steorra.core.network.bedrock.packet;

import com.jaiden.steorra.api.command.*;
import com.jaiden.steorra.core.network.bedrock.BedrockBinary;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CommandPacketTest {
    @Test
    void sendsTypedOptionalClearParameters() {
        var commands = new CommandManager();
        commands.init();
        var clear = commands.getCommands().stream().filter(c -> c.getName().equals("clear")).findFirst().orElseThrow();
        var entry = new BedrockCommands.Entry("clear", "", true, com.jaiden.steorra.core.network.bedrock.CommandPackets.describe(clear.getOverloads()));
        var buffer = BedrockCommands.encodeAvailable(new BedrockCommands.Available(List.of(entry)));
        try {
            buffer.skipBytes(5);
            assertEquals(1, BedrockBinary.readUnsignedVarInt(buffer));
            assertEquals("clear", BedrockBinary.readString(buffer, 32));
            assertEquals("", BedrockBinary.readString(buffer, 32));
            buffer.skipBytes(2);
            assertEquals("any", BedrockBinary.readString(buffer, 32));
            buffer.skipBytes(5);
            assertEquals(1, BedrockBinary.readUnsignedVarInt(buffer));
            assertFalse(buffer.readBoolean());
            assertEquals(4, BedrockBinary.readUnsignedVarInt(buffer));
            for (int symbol : new int[]{8, 56, 1, 1}) {
                assertFalse(BedrockBinary.readString(buffer, 32).isEmpty());
                assertEquals(0x100000 | symbol, buffer.readIntLE());
                assertTrue(buffer.readBoolean());
                assertEquals(0, buffer.readByte());
            }
            assertEquals(2, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}
