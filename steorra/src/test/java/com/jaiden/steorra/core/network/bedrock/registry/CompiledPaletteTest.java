package com.jaiden.steorra.core.network.bedrock.registry;

import com.jaiden.steorra.api.nbt.NbtFormat;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class CompiledPaletteTest {
    @Test
    void compiledPaletteMatchesEveryCanonicalState() throws IOException {
        var data = CompiledPalette.read();
        assertNotNull(data);
        assertTrue(data.canonical());
        var actual = data.blockStates();
        assertTrue(actual.frozen());
        try (var stream = getClass().getResourceAsStream(BedrockVanillaBlockData.RESOURCE_PATH)) {
            assertNotNull(stream);
            var source = BedrockBlockPaletteLoader.load(stream.readAllBytes(), NbtFormat.NETWORK);
            var expected = source.blockStates();
            assertEquals(expected.typeCount(), actual.typeCount());
            assertEquals(expected.stateCount(), actual.stateCount());
            assertEquals(expected.stateCount(), data.runtimeStateCount());
            for (var type : expected.types()) {
                var loaded = actual.type(type.identifier());
                assertEquals(type.defaultState(), loaded.defaultState());
                assertEquals(type.properties().size(), loaded.properties().size());
                for (int i = 0; i < type.properties().size(); i++) {
                    var property = type.properties().get(i);
                    var other = loaded.properties().get(i);
                    assertEquals(property.name(), other.name());
                    assertEquals(property.allowedValues(), other.allowedValues());
                    assertEquals(property.defaultValue(), other.defaultValue());
                }
            }
            for (int id = 0; id < expected.stateCount(); id++) {
                var original = expected.state(id);
                var state = actual.state(id);
                assertEquals(original.identifier(), state.identifier());
                assertEquals(original.properties(), state.properties());
                assertEquals(original.localIndex(), state.localIndex());
                assertEquals(31 * original.identifier().hashCode() + original.properties().hashCode(), state.hashCode());
                assertEquals(id, actual.stateId(original));
                assertSame(state, state.type().state(original.properties()));
                int networkId = source.runtimeIds().runtimeId(original);
                assertEquals(networkId, data.runtimeIds().runtimeId(state));
                assertSame(state, data.runtimeIds().state(networkId));
            }
        }
    }
}
