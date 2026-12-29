package com.jaiden.steorra.api.command;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;
import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public final class CommandTargets {
    private static final Set<String> FILTERS = Set.of("x", "y", "z", "r", "rm", "c", "name", "m");

    private final List<SteorraPlayer> players;
    private final SteorraPlayer self;
    private final World defaultWorld;

    public CommandTargets(CommandSender sender, List<SteorraPlayer> online) {
        this(sender, online, null);
    }

    public CommandTargets(CommandSender sender, List<SteorraPlayer> online, World defaultWorld) {
        players = online.stream().filter(p -> p.initialized() && !p.closed()).toList();
        self = players.stream().filter(p -> p.uniqueId().equals(sender.playerId())).findFirst().orElse(null);
        this.defaultWorld = defaultWorld;
    }

    public static CommandTargets online(CommandSender sender) {
        var server = Server.getInstance();
        if (server == null) throw new IllegalArgumentException("Online targets require a running server.");
        return new CommandTargets(sender, server.getPlayerManager().onlinePlayers(), server.getDefaultWorld());
    }

    public SteorraPlayer senderPlayer() { return self; }

    public List<SteorraPlayer> select(String selector) {
        if (selector == null) selector = "@s";
        List<SteorraPlayer> matches;
        if (selector.startsWith("@")) {
            matches = resolve(selector);
        } else {
            String name = selector;
            matches = players.stream().filter(p -> p.username().equalsIgnoreCase(name)).toList();
        }
        if (matches.isEmpty()) throw new IllegalArgumentException("No online player matches " + selector + ".");
        return matches;
    }

    public SteorraPlayer single(String selector) {
        var matches = select(selector);
        if (matches.size() != 1) throw new IllegalArgumentException("Selector must match exactly one player.");
        return matches.getFirst();
    }

    public String[] joinNames(String[] args) {
        var joined = new ArrayList<String>();
        for (int start = 0; start < args.length; ) {
            int end = args.length;
            while (end > start + 1 && !isOnline(String.join(" ", Arrays.copyOfRange(args, start, end)))) end--;
            joined.add(String.join(" ", Arrays.copyOfRange(args, start, end)));
            start = end;
        }
        return joined.toArray(String[]::new);
    }

    private boolean isOnline(String name) {
        return players.stream().anyMatch(p -> p.username().equalsIgnoreCase(name));
    }

    private List<SteorraPlayer> resolve(String selector) {
        int bracket = selector.indexOf('[');
        String type = bracket < 0 ? selector : selector.substring(0, bracket);
        Map<String, String> filters = bracket < 0 ? Map.of() : parseFilters(selector, bracket);

        List<SteorraPlayer> candidates = switch (type) {
            case "@a", "@p", "@r" -> players;
            case "@s" -> {
                if (self == null) throw new IllegalArgumentException("@s requires a player sender.");
                yield List.of(self);
            }
            default -> throw new IllegalArgumentException("Unsupported selector: " + type);
        };
        var name = nameFilter(filters.get("name"));
        var mode = modeFilter(filters.get("m"));
        var matches = new ArrayList<>(candidates.stream().filter(name.and(mode)).toList());

        boolean positional = type.equals("@p") || filters.containsKey("r") || filters.containsKey("rm")
                || filters.containsKey("x") || filters.containsKey("y") || filters.containsKey("z");
        boolean byDistance = type.equals("@p") || (filters.containsKey("c") && !type.equals("@r"));
        if (positional || byDistance) {
            var world = self == null ? defaultWorld : self.world();
            if (world == null) throw new IllegalArgumentException("A positional selector requires a world.");
            double offset = BedrockProtocol.PLAYER_POSITION_OFFSET;
            double baseX = self == null ? world.spawn().x() : self.x();
            double baseY = self == null ? world.spawn().y() + offset : self.y();
            double baseZ = self == null ? world.spawn().z() : self.z();
            double x = coordinate(filters.get("x"), baseX, 0);
            double y = coordinate(filters.get("y"), baseY, offset);
            double z = coordinate(filters.get("z"), baseZ, 0);
            double max = radius(filters, "r", Double.POSITIVE_INFINITY);
            double min = radius(filters, "rm", 0);

            var distances = new HashMap<SteorraPlayer, Double>();
            for (var player : matches) {
                if (player.world() != world) continue;
                double distance = distanceSquared(player, x, y, z);
                if (distance >= min * min && distance <= max * max) distances.put(player, distance);
            }
            matches.removeIf(p -> !distances.containsKey(p));
            matches.sort(Comparator.comparingDouble(distances::get));
        }
        if (type.equals("@r")) Collections.shuffle(matches);

        boolean one = type.equals("@p") || type.equals("@r");
        int count = filters.containsKey("c") ? count(filters.get("c")) : one ? 1 : matches.size();
        if (count < 0) Collections.reverse(matches);
        return List.copyOf(matches.subList(0, (int) Math.min(Math.abs((long) count), matches.size())));
    }

    static int selectorEnd(String input, int bracket) {
        boolean quoted = false;
        for (int i = bracket + 1; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '"') quoted = !quoted;
            if (quoted) continue;
            if (ch == '[') throw new IllegalArgumentException("Unexpected [ in selector.");
            if (ch == ']') {
                if (i + 1 < input.length() && !Character.isWhitespace(input.charAt(i + 1)))
                    throw new IllegalArgumentException("Use a space after a selector.");
                return i + 1;
            }
        }
        throw new IllegalArgumentException(quoted ? "Missing closing quote in selector." : "Missing ] in selector.");
    }

    private static Map<String, String> parseFilters(String selector, int bracket) {
        if (selectorEnd(selector, bracket) != selector.length())
            throw new IllegalArgumentException("Unexpected text after selector.");
        var filters = new HashMap<String, String>();
        String body = selector.substring(bracket + 1, selector.length() - 1);
        if (body.isBlank()) return filters;
        boolean quoted = false;
        int start = 0;
        for (int i = 0; i <= body.length(); i++) {
            if (i < body.length()) {
                char ch = body.charAt(i);
                if (ch == '"') quoted = !quoted;
                if (quoted || ch != ',') continue;
            }
            String part = body.substring(start, i);
            start = i + 1;
            int equals = part.indexOf('=');
            if (equals < 0) throw new IllegalArgumentException("Expected filter=value, got: " + part.strip());
            String key = part.substring(0, equals).strip().toLowerCase(Locale.ROOT);
            if (!FILTERS.contains(key)) throw new IllegalArgumentException("Unsupported filter: " + key);
            if (filters.put(key, part.substring(equals + 1).strip()) != null) {
                throw new IllegalArgumentException("Duplicate filter: " + key);
            }
        }
        return filters;
    }

    private static Predicate<SteorraPlayer> nameFilter(String filter) {
        if (filter == null) return player -> true;
        boolean negated = filter.startsWith("!");
        String value = negated ? filter.substring(1) : filter;
        boolean quoted = value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"");
        String name = quoted ? value.substring(1, value.length() - 1) : value;
        if (name.isBlank() || !name.equals(name.strip()) || name.contains("\"") || name.startsWith("!")
                || !quoted && (name.contains("=") || name.chars().anyMatch(Character::isWhitespace))) {
            throw new IllegalArgumentException("Expected a player name. Quote names containing spaces.");
        }
        return player -> player.username().equalsIgnoreCase(name) != negated;
    }

    private static Predicate<SteorraPlayer> modeFilter(String filter) {
        if (filter == null) return player -> true;
        boolean negated = filter.startsWith("!");
        int mode = switch ((negated ? filter.substring(1) : filter).toLowerCase(Locale.ROOT)) {
            case "0", "s", "survival" -> 0;
            case "1", "c", "creative" -> 1;
            case "2", "a", "adventure" -> 2;
            case "3", "6", "sp", "spectator" -> 6;
            default -> throw new IllegalArgumentException("Unknown game mode: " + filter);
        };
        return player -> (player.gameMode() == mode) != negated;
    }

    private static double coordinate(String value, double base, double offset) {
        if (value == null) return base;
        if (!value.startsWith("~")) return number(value) + offset;
        return value.length() == 1 ? base : base + number(value.substring(1));
    }

    private static double radius(Map<String, String> filters, String key, double fallback) {
        String value = filters.get(key);
        if (value == null) return fallback;
        double radius = number(value);
        if (radius < 0) throw new IllegalArgumentException(key + " cannot be negative.");
        return radius;
    }

    private static double number(String value) {
        try {
            double number = Double.parseDouble(value);
            if (Double.isFinite(number)) return number;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException("Invalid number: " + value);
    }

    private static int count(String value) {
        try {
            int count = Integer.parseInt(value);
            if (count != 0) return count;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException("c must be a non-zero whole number.");
    }

    private static double distanceSquared(SteorraPlayer player, double x, double y, double z) {
        double dx = player.x() - x, dy = player.y() - y, dz = player.z() - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
