package com.jaiden.steorra.core.security;

import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AccessRulesTest {
    @Test
    void accountPermissionsRequireAuthenticationAndSurviveRestarts(@TempDir Path directory) {
        var path = directory.resolve("access.properties");
        var operators = directory.resolve("operators.tsv");
        var id = UUID.randomUUID();
        var verified = new BedrockIdentity("Player", id, "123", "", null, Map.of(), true);
        var unverified = new BedrockIdentity("Player", id, "123", "", null, Map.of(), false);
        var other = new BedrockIdentity("Player", UUID.randomUUID(), "456", "", null, Map.of(), true);
        var rules = new AccessRules(true, Set.of());
        rules.open(path);
        rules.set("allow.xuid:123", "true");
        var store = new com.jaiden.steorra.core.player.OperatorStore(operators);
        assertThrows(IllegalArgumentException.class, () -> store.grant(unverified));
        assertTrue(store.grant(verified));
        var restarted = new com.jaiden.steorra.core.player.OperatorStore(operators);
        rules = new AccessRules(true, Set.of());
        rules.open(path);
        assertNull(rules.denial(verified));
        assertEquals("Authentication required.", rules.denial(unverified));
        assertEquals("You are not on the server whitelist.", rules.denial(other));
        assertTrue(restarted.isOperator(verified));
        assertFalse(restarted.isOperator(unverified));
        assertFalse(restarted.isOperator(other));
        assertTrue(restarted.revoke("123"));
        assertFalse(new com.jaiden.steorra.core.player.OperatorStore(operators).isOperator(verified));
    }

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
