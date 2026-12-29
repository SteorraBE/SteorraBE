package com.jaiden.steorra.api.command;

import java.util.*;
import java.util.stream.Collectors;

public record CommandOverload(List<CommandParameter> parameters) {
    public CommandOverload(CommandParameter... parameters) { this(List.of(parameters)); }

    public CommandOverload {
        parameters = List.copyOf(parameters);
        var names = new HashSet<String>();
        boolean optional = false;
        for (int i = 0; i < parameters.size(); i++) {
            var p = parameters.get(i);
            if (!names.add(p.name()) || optional && !p.optional()
                    || p.type() == CommandParameter.Type.TEXT && i != parameters.size() - 1)
                throw new IllegalArgumentException("Invalid command parameter order or duplicate name: " + p.name());
            optional = p.optional();
        }
    }

    public String usage() {
        return parameters.stream().map(CommandParameter::usage).collect(Collectors.joining(" "));
    }

    Map<String, String> match(String[] args) {
        var values = new LinkedHashMap<String, String>();
        int i = 0;
        for (var p : parameters) {
            if (i == args.length && p.optional()) break;
            if (i == args.length || args[i].isBlank()) return null;
            int start = i;
            try {
                switch (p.type()) {
                    case INTEGER -> Integer.parseInt(args[i++]);
                    case FLOAT -> { if (!Float.isFinite(Float.parseFloat(args[i++]))) return null; }
                    case POSITION -> {
                        if (args.length - i < 3) return null;
                        boolean local = args[i].startsWith("^");
                        for (int axis = 0; axis < 3; axis++) {
                            String token = args[i++];
                            if (local != token.startsWith("^")) return null;
                            if (local || token.startsWith("~")) {
                                token = token.substring(1);
                                if (token.isEmpty()) continue;
                            }
                            if (!Float.isFinite(Float.parseFloat(token))) return null;
                        }
                    }
                    case TEXT -> i = args.length;
                    default -> i++;
                }
            } catch (NumberFormatException invalid) {
                return null;
            }
            values.put(p.name(), String.join(" ", Arrays.copyOfRange(args, start, i)));
        }
        return i == args.length ? Map.copyOf(values) : null;
    }
}
