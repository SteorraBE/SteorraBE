package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.packet.BedrockCommands.*;
import java.util.List;

public final class CommandPackets {
    private CommandPackets() {}

    public static List<CommandOverload> describe(List<com.jaiden.steorra.api.command.CommandOverload> overloads) {
        return overloads.stream().map(o -> new CommandOverload(o.parameters().stream()
                .map(p -> new CommandParameter(p.name(), CommandParameter.Type.valueOf(p.type().name()), p.optional()))
                .toList())).toList();
    }
}
