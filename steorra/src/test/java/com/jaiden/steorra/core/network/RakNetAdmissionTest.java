package com.jaiden.steorra.core.network;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class RakNetAdmissionTest {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final InetAddress LOCAL = InetAddress.getLoopbackAddress();

    @Test
    void packetBurstExtendsCapacityWithoutChangingSustainedRate() {
        var normal = new NetworkPolicy(Map.of()).packetBudget();
        assertTrue(normal.take(300, SECOND));
        assertFalse(normal.take(1, SECOND));
        var budget = new NetworkPolicy(Map.of("packet-burst-seconds", 3)).packetBudget();
        assertTrue(budget.take(900, SECOND));
        assertFalse(budget.take(1, SECOND));
        assertTrue(budget.take(300, SECOND * 2));
        assertFalse(budget.take(1, SECOND * 2));
        assertThrows(IllegalArgumentException.class, () -> new NetworkPolicy(Map.of("packet-burst-seconds", 4)));
    }

    @Test
    void cookiesRequireTheOriginalPortAndExpireAfterThePreviousWindow() {
        var signer = new RakNetCookie();
        var sender = new InetSocketAddress(LOCAL, 19132);
        long window = TimeUnit.MILLISECONDS.toNanos(RakNetConstants.HANDSHAKE_TIMEOUT_MILLIS);
        int cookie = signer.issue(sender, window - 1);
        assertTrue(signer.valid(sender, cookie, window - 1));
        assertFalse(signer.valid(new InetSocketAddress(LOCAL, 19133), cookie, window - 1));
        assertTrue(signer.valid(sender, cookie, window));
        assertFalse(signer.valid(sender, cookie, 2 * window));
    }

    @Test
    void defaultBudgetIsSeparateFromConnectedTraffic() {
        var policy = new NetworkPolicy(Map.of());
        for (int i = 0; i < 32; i++) assertTrue(policy.allowOffline(LOCAL, i));
        assertFalse(policy.allowOffline(LOCAL, SECOND - 1));
        assertTrue(policy.allow(LOCAL, true, false, SECOND - 1));
        assertTrue(policy.allowOffline(LOCAL, SECOND));
        assertFalse(policy.allowOffline(LOCAL, SECOND));
        assertTrue(policy.allowOffline(LOCAL, SECOND + 1));
    }

    @Test
    void sharedBucketsAndGlobalQuotaOnlyChargeAdmittedRequests() throws Exception {
        var policy = new NetworkPolicy(Map.of("offline-packets-per-bucket-second", 2,
                "offline-packets-global-second", 3));
        var first = InetAddress.getByName("192.0.2.1");
        var shared = InetAddress.getByName("192.0.6.1");
        var second = InetAddress.getByName("192.0.2.2");
        assertTrue(policy.allowOffline(first, 0));
        assertTrue(policy.allowOffline(shared, 1));
        assertFalse(policy.allowOffline(first, 2));
        assertTrue(policy.allowOffline(second, 3));
        assertFalse(policy.allowOffline(second, 4));
        assertTrue(policy.allowOffline(second, SECOND));
        assertFalse(policy.allowOffline(second, SECOND + 1));
        assertTrue(policy.allowOffline(first, SECOND + 1));
    }

    @Test
    void invalidLimitsFailAtStartup() {
        assertThrows(IllegalArgumentException.class,
                () -> new NetworkPolicy(Map.of("offline-packets-per-bucket-second", 0)));
        assertThrows(IllegalArgumentException.class,
                () -> new NetworkPolicy(Map.of("offline-packets-global-second", 100001)));
    }
}
