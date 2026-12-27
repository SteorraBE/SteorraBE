package com.jaiden.steorra.core;

import com.jaiden.steorra.api.command.CommandSender;

import java.util.Map;

public class ConsoleSender implements CommandSender {
    @Override
    public boolean hasPermission(String permission) {
        return true;
    }

    private static final Map<Character, String> ANSI_CODES = Map.ofEntries(
        Map.entry('0', "\u001B[30m"),
        Map.entry('1', "\u001B[34m"),
        Map.entry('2', "\u001B[32m"),
        Map.entry('3', "\u001B[36m"),
        Map.entry('4', "\u001B[31m"),
        Map.entry('5', "\u001B[35m"),
        Map.entry('6', "\u001B[33m"),
        Map.entry('7', "\u001B[37m"),
        Map.entry('8', "\u001B[90m"),
        Map.entry('9', "\u001B[94m"),
        Map.entry('a', "\u001B[92m"),
        Map.entry('b', "\u001B[96m"),
        Map.entry('c', "\u001B[91m"),
        Map.entry('d', "\u001B[95m"),
        Map.entry('e', "\u001B[93m"),
        Map.entry('f', "\u001B[97m"),
        Map.entry('r', "\u001B[0m")
    );

    private String translateColors(String message) {
        if (!ServerConsole.color()) return message.replaceAll("(?i)\u00a7[0-9a-fk-or]", "");
        for (Map.Entry<Character, String> entry : ANSI_CODES.entrySet()) {
            message = message.replace("§" + entry.getKey(), entry.getValue());
        }
        return message + "\u001B[0m";
    }

    @Override
    public void sendMessage(String message) {
        System.out.println(translateColors(message));
    }
}
