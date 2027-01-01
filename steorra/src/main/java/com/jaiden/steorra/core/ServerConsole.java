package com.jaiden.steorra.core;

import com.jaiden.steorra.core.extension.ExtensionApi;
import com.jaiden.steorra.core.logging.ServerLog;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class ServerConsole {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private static final String SKY = "96", GOLD = "93", LIGHT = "97", MUTED = "90", GREEN = "92";
    private static final boolean COLOR = colorsEnabled();
    private final ServerLog log;

    ServerConsole(ServerLog log) {
        this.log = log;
    }

    private static boolean colorsEnabled() {
        if (System.getenv("NO_COLOR") != null || "dumb".equals(System.getenv("TERM"))) return false;
        var override = System.getenv("STEORRA_COLOR");
        if (override != null) return "always".equalsIgnoreCase(override);
        if (Boolean.getBoolean("steorra.terminal")) return true;
        return System.console() != null && (System.getenv("WT_SESSION") != null || System.getenv("TERM") != null
                || System.getenv("ANSICON") != null || !System.getProperty("os.name").startsWith("Windows"));
    }

    static boolean color() { return COLOR; }

    private static String tint(String style, String text) {
        return COLOR ? "\033[" + style + "m" + text + "\033[0m" : text;
    }

    private static String text(String value) {
        return value.replaceAll("[\\p{Cc}\\p{Cf}]", "?");
    }

    void banner() {
        log.display("");
        log.display(tint(GOLD, "       /\\"));
        log.display(tint(GOLD, "    __/  \\__") + "    " + tint("1;97", "STEORRA")
                + tint("1;96", "BE") + "  " + tint(SKY, Server.VERSION));
        log.display(tint(GOLD, "    \\      /") + "    Bedrock " + BedrockProtocol.MINECRAFT_VERSION
                + tint(MUTED, "  /  ") + "Protocol " + BedrockProtocol.PROTOCOL_VERSION);
        log.display(tint(GOLD, "    /__  __\\") + "    Extension API " + ExtensionApi.VERSION
                + tint(MUTED, "  /  ") + "Java " + Runtime.version().feature());
        log.display(tint(GOLD, "       \\/"));
        log.display("");
    }

    void row(String label, String value) {
        log.display("    " + tint(SKY, String.format(Locale.ROOT, "%-11s", label)) + " " + tint(LIGHT, text(value)));
    }

    void status(String label, String message) {
        String style = switch (label) {
            case "READY" -> GREEN;
            case "WARN" -> GOLD;
            case "STOP" -> MUTED;
            default -> SKY;
        };
        String now = CLOCK.format(LocalTime.now());
        log.display("  " + tint(MUTED, now) + "  " + tint(style, String.format(Locale.ROOT, "%-7s", label))
                + " " + text(message));
        log.detail(now + " [" + label + "] " + message);
    }

    void ready(long elapsedMillis) {
        log.display("");
        status("READY", "Steorra Server started!  " + String.format(Locale.ROOT, "%.2f s", elapsedMillis / 1000.0));
        log.display(tint(MUTED, "                    Type help for commands or stop to shut down."));
        log.display("");
    }
}
