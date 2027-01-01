package com.jaiden.steorra.core.network;

import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.TimingsProfiler;
import com.jaiden.steorra.core.network.bedrock.BedrockSession;
import com.jaiden.steorra.core.network.bedrock.BedrockTransport;
import com.jaiden.steorra.core.network.bedrock.auth.BedrockIdentity;
import com.jaiden.steorra.core.security.AccessRules;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public record GameplayHost(Supplier<AccessRules> rules, IntSupplier players) implements NetworkHost {
    @Override public BedrockSession open(BedrockTransport transport, NetworkPolicy policy) {
        return new BedrockSession(transport, policy);
    }
    @Override public String denial(BedrockIdentity identity) { return rules.get().denial(identity); }
    @Override public String name() { return "Steorra " + Server.VERSION; }
    @Override public int online(int connected) { return players.getAsInt(); }
    @Override public void startSection(String name) { TimingsProfiler.startSection(name); }
    @Override public void endSection(String name) { TimingsProfiler.endSection(name); }
}
