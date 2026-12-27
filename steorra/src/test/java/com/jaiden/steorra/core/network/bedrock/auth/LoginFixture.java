package com.jaiden.steorra.core.network.bedrock.auth;

import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;
import com.jaiden.steorra.core.network.bedrock.crypto.BedrockCrypto;
import com.jaiden.steorra.core.network.bedrock.packet.LoginPacket;
import org.jose4j.json.JsonUtil;
import org.jose4j.jws.JsonWebSignature;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

public final class LoginFixture {
    static final long NOW = 1_800_000_000L;
    static final String ISSUER = "https://example.invalid/";
    private final KeyPair client = BedrockCrypto.createServerKeyPair();
    private final KeyPair authority = BedrockCrypto.createServerKeyPair();
    private final KeyPair delegate = BedrockCrypto.createServerKeyPair();
    private final KeyPair online;
    public final BedrockAuthService service;

    public LoginFixture() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        online = generator.generateKeyPair();
        service = new BedrockAuthService(Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC),
                (ECPublicKey) authority.getPublic(), ISSUER, (signature, nesting) -> online.getPublic());
    }

    public PublicKey clientKey() {
        return client.getPublic();
    }

    private static String encoded(KeyPair pair) {
        return Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
    }

    static String sign(KeyPair pair, String algorithm, Map<String, Object> claims) throws Exception {
        var jwt = new JsonWebSignature();
        jwt.setAlgorithmHeaderValue(algorithm);
        if (algorithm.startsWith("ES")) jwt.setHeader("x5u", encoded(pair));
        jwt.setKey(pair.getPrivate());
        jwt.setPayload(JsonUtil.toJson(claims));
        return jwt.getCompactSerialization();
    }

    public LoginPacket online(String algorithm, Map<String, Object> overrides) throws Exception {
        Map<String, Object> claims = new HashMap<>(Map.of("iss", ISSUER, "sub", "player",
                "aud", "api://auth-minecraft-services/multiplayer", "exp", Instant.now().getEpochSecond() + 300,
                "cpk", encoded(client), "xid", "123", "xname", "Tester"));
        claims.putAll(overrides);
        return login("Token", sign(online, algorithm, claims));
    }

    public LoginPacket certificate(boolean expired) throws Exception {
        return legacy(1, "exp", expired ? NOW : NOW + 60);
    }

    public byte[] handshakeReply(String jwt) throws Exception {
        var signature = new JsonWebSignature();
        signature.setCompactSerialization(jwt);
        var decoder = Base64.getDecoder();
        var spec = new java.security.spec.X509EncodedKeySpec(decoder.decode(signature.getHeader("x5u")));
        var server = java.security.KeyFactory.getInstance("EC").generatePublic(spec);
        signature.setKey(server);
        var salt = decoder.decode((String) JsonUtil.parseJson(signature.getPayload()).get("salt"));
        var key = BedrockCrypto.deriveSecretKey(client.getPrivate(), server, salt);
        var cipher = new com.jaiden.steorra.core.network.bedrock.crypto.BedrockEncryption(key);
        return cipher.encrypt(new byte[]{(byte) BedrockProtocol.COMPRESSION_HEADER_NONE,
                1, BedrockProtocol.CLIENT_TO_SERVER_HANDSHAKE_PACKET});
    }

    LoginPacket legacy(int changed, String field, Object value) throws Exception {
        var chain = new ArrayList<String>();
        KeyPair[] keys = {client, authority, delegate, client};
        for (int index = 0; index < 3; index++) {
            Map<String, Object> claims = new HashMap<>();
            claims.put("identityPublicKey", encoded(keys[index + 1]));
            claims.put("exp", NOW + 60);
            claims.put("nbf", NOW);
            if (index == 2) claims.put("extraData", Map.of("displayName", "Tester",
                    "identity", "00000000-0000-0000-0000-000000000001", "XUID", "123"));
            if (index == changed) {
                if (value == null) claims.remove(field);
                else claims.put(field, value);
            }
            chain.add(sign(keys[index], "ES384", claims));
        }
        return login("Certificate", JsonUtil.toJson(Map.of("chain", chain)));
    }

    private LoginPacket login(String key, String value) throws Exception {
        String auth = JsonUtil.toJson(Map.of("AuthenticationType", 0, key, value));
        return new LoginPacket(BedrockProtocol.PROTOCOL_VERSION, auth, sign(client, "ES384", Map.of("DeviceModel", "Test")));
    }
}
