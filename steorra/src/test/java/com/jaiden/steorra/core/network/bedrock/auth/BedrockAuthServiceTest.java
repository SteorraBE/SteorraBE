package com.jaiden.steorra.core.network.bedrock.auth;

import com.jaiden.steorra.core.network.bedrock.crypto.BedrockCrypto;
import com.jaiden.steorra.core.network.bedrock.packet.LoginPacket;
import org.jose4j.json.JsonUtil;
import org.jose4j.jwt.consumer.InvalidJwtException;
import org.jose4j.lang.InvalidAlgorithmException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static com.jaiden.steorra.core.network.bedrock.auth.LoginFixture.NOW;
import static org.junit.jupiter.api.Assertions.*;

class BedrockAuthServiceTest {
    private static LoginFixture fixture;

    @BeforeAll
    static void setup() throws Exception {
        fixture = new LoginFixture();
    }

    @Test
    void acceptsSignedOnlineAndLegacyIdentities() throws Exception {
        for (var login : new LoginPacket[]{fixture.online("RS256", Map.of()), fixture.legacy(-1, "", null)}) {
            var identity = fixture.service.authenticate(login);
            assertTrue(identity.authenticated());
            assertEquals(fixture.clientKey(), identity.identityPublicKey());
            assertEquals("123", identity.xuid());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void checksDatesOnEveryCertificate(int index) throws Exception {
        for (Object expiry : new Object[]{NOW, NOW - 1, null, "invalid", NOW + 0.5}) {
            var packet = fixture.legacy(index, "exp", expiry);
            var failure = assertThrows(IllegalArgumentException.class, () -> fixture.service.authenticate(packet));
            assertTrue(failure.getMessage().contains("entry " + index));
        }
        for (Object start : new Object[]{NOW + 1, "invalid"}) {
            var packet = fixture.legacy(index, "nbf", start);
            assertThrows(IllegalArgumentException.class, () -> fixture.service.authenticate(packet));
        }
        assertTrue(fixture.service.authenticate(fixture.legacy(index, "nbf", null)).authenticated());
    }

    @Test
    void rejectsUntrustedCertificateAuthority() throws Exception {
        var packet = fixture.legacy(-1, "", null);
        assertThrows(IllegalArgumentException.class, () -> new BedrockAuthService().authenticate(packet));
    }

    @Test
    void rejectsOtherOnlineSigningAlgorithms() throws Exception {
        var packet = fixture.online("RS512", Map.of());
        assertThrows(IllegalArgumentException.class, () -> fixture.service.authenticate(packet));
    }

    @Test
    void checksOnlineIssuerAudienceAndTime() throws Exception {
        for (String claim : new String[]{"iss", "aud", "exp", "nbf"}) {
            Object value = switch (claim) {
                case "exp" -> 1L;
                case "nbf" -> 4_000_000_000L;
                default -> "unexpected";
            };
            var packet = fixture.online("RS256", Map.of(claim, value));
            assertThrows(InvalidJwtException.class, () -> fixture.service.authenticate(packet));
        }
    }

    @Test
    void rejectsGuestSelfSignedAndInvalidAuthenticationTypes() throws Exception {
        var login = fixture.certificate(false);
        var info = new java.util.HashMap<>(JsonUtil.parseJson(login.authInfoJson()));
        for (Object type : new Object[]{1, 2, 0.5, 4_294_967_296L, "0"}) {
            info.put("AuthenticationType", type);
            var packet = new LoginPacket(login.protocolVersion(), JsonUtil.toJson(info), login.clientDataJwt());
            assertThrows(IllegalArgumentException.class, () -> fixture.service.authenticate(packet));
        }
    }

    @Test
    void invalidOnlineTokenCannotFallBackToAValidCertificate() throws Exception {
        var login = fixture.certificate(false);
        var info = new java.util.HashMap<>(JsonUtil.parseJson(login.authInfoJson()));
        var other = fixture.online("RS512", Map.of());
        info.put("Token", JsonUtil.parseJson(other.authInfoJson()).get("Token"));
        var packet = new LoginPacket(login.protocolVersion(), JsonUtil.toJson(info), login.clientDataJwt());
        assertThrows(IllegalArgumentException.class, () -> fixture.service.authenticate(packet));
    }

    @Test
    void rejectsOtherClientDataAlgorithms() throws Exception {
        var generator = java.security.KeyPairGenerator.getInstance("EC");
        generator.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"));
        var client = generator.generateKeyPair();
        var key = java.util.Base64.getEncoder().encodeToString(client.getPublic().getEncoded());
        var login = fixture.online("RS256", Map.of("cpk", key));
        var data = LoginFixture.sign(client, "ES256", Map.of("DeviceModel", "Other"));
        var packet = new LoginPacket(login.protocolVersion(), login.authInfoJson(), data);
        assertThrows(InvalidAlgorithmException.class, () -> fixture.service.authenticate(packet));
    }

    @Test
    void rejectsClientDataSignedByAnotherKey() throws Exception {
        var login = fixture.online("RS256", Map.of());
        String other = LoginFixture.sign(BedrockCrypto.createServerKeyPair(), "ES384", Map.of("DeviceModel", "Other"));
        var packet = new LoginPacket(login.protocolVersion(), login.authInfoJson(), other);
        assertThrows(IllegalArgumentException.class, () -> fixture.service.authenticate(packet));
    }
}
