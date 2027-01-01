package com.jaiden.steorra.core.security;

import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AccessRulesTest {
    @Test
    void linkedBansSurviveRenameAndReloadWithoutRemovingIndependentBans(@TempDir Path directory) {
        var path = directory.resolve("access.properties");
        var rules = new AccessRules(false, Set.of());
        rules.open(path);
        rules.ban("FirstName", "123", "test");
        rules.open(path);
        var renamed = new BedrockIdentity("NewName", UUID.randomUUID(), "123", "", null, Map.of(), true);
        assertEquals("Banned: test", rules.denial(renamed));
        rules.unban("firstname");
        assertNull(rules.denial(renamed));
        rules.ban("FirstName", "123", "name");
        rules.ban("xuid:123", "", "independent");
        rules.unban("firstname");
        assertEquals("Banned: independent", rules.denial(renamed));
    }
}
