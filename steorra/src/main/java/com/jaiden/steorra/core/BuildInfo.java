package com.jaiden.steorra.core;

import com.jaiden.steorra.core.extension.ExtensionApi;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;

import java.io.IOException;
import java.net.JarURLConnection;
import java.util.jar.Attributes;

public final class BuildInfo {
    private static final Attributes BUILD = attributes();

    private BuildInfo() {}

    private static Attributes attributes() {
        var url = BuildInfo.class.getResource("BuildInfo.class");
        if (url != null && "jar".equals(url.getProtocol())) {
            try {
                return ((JarURLConnection) url.openConnection()).getManifest().getMainAttributes();
            } catch (IOException ignored) {
                return new Attributes();
            }
        }
        return new Attributes();
    }

    private static String value(String name, String fallback) {
        String value = BUILD.getValue("Steorra-" + name);
        return value == null || value.isBlank() ? fallback : value;
    }

    public static String summary() {
        return "SteorraBE " + Server.VERSION + " | " + value("Channel", "development")
                + " | Build " + value("Build", "local") + " (" + value("Commit", "local") + ")"
                + " | API " + ExtensionApi.VERSION + " | Bedrock " + BedrockProtocol.MINECRAFT_VERSION
                + " (" + BedrockProtocol.PROTOCOL_VERSION + ") | Network " + value("Network", "local")
                + " | Java " + Runtime.version().feature();
    }
}
