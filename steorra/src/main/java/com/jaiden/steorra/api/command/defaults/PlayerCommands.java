package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.gameplay.Brewing;
import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandManager;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.gameplay.MobSpecies;
import com.jaiden.steorra.core.network.bedrock.BedrockSession;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

public final class PlayerCommands {
    private PlayerCommands() {}

    public static void register(CommandManager commands) {
        commands.register(new TeleportCommand());
        commands.register(new ClearCommand());
        add(commands, "gamemode", "Change a player's game mode",
                "<survival|creative|adventure|spectator> [player]", PlayerCommands::gameMode, "gm");
        add(commands, "give", "Give a supported item to an online player", "<player> <item> [count] [potion-id]",
                PlayerCommands::give);
        add(commands, "summon", "Spawn a cow, chicken, or zombie", "<cow|chicken|zombie> [x y z]", PlayerCommands::summon);
        add(commands, "setblock", "Set a block at absolute coordinates", "<x> <y> <z> <block>",
                PlayerCommands::setBlock);
        add(commands, "op", "Grant operator access to an online player", "<player>",
                context -> operator(context, true));
        add(commands, "deop", "Revoke operator access", "<player|xuid>",
                context -> operator(context, false));
        add(commands, "ops", "List server operators", "", PlayerCommands::listOperators);
        add(commands, "time", "Set the world clock", "<day|night|ticks>", PlayerCommands::time);
        add(commands, "weather", "Set local weather", "<clear|rain|thunder> [seconds]", PlayerCommands::weather);
        add(commands, "world", "List worlds or travel to a world", "[name]", PlayerCommands::world);
        add(commands, "spawn", "Return to your world's spawn", "", PlayerCommands::spawn);
        add(commands, "say", "Broadcast a server message", "<message>", PlayerCommands::broadcast);
    }

    private static void add(CommandManager commands, String name, String description, String arguments,
                            Consumer<CommandContext> action, String... aliases) {
        commands.register(new CommandNode(name, description, "steorra.command." + name, aliases) {
            @Override public String getUsage() {
                return arguments.isEmpty() ? super.getUsage() : super.getUsage() + " " + arguments;
            }

            @Override public void execute(CommandContext context) {
                action.accept(context);
            }
        });
    }

    private static void gameMode(CommandContext context) {
        String[] args = context.getArgs();
        if (args.length == 0) {
            context.getSender().sendMessage("Usage: /gamemode <survival|creative|adventure|spectator> [player]");
            return;
        }
        int mode = switch (args[0].toLowerCase(Locale.ROOT)) {
            case "0", "s", "survival" -> 0;
            case "1", "c", "creative" -> 1;
            case "2", "a", "adventure" -> 2;
            case "3", "6", "sp", "spectator" -> 6;
            default -> -1;
        };
        String name = switch (mode) {
            case 0 -> "Survival";
            case 1 -> "Creative";
            case 2 -> "Adventure";
            case 6 -> "Spectator";
            default -> "";
        };
        if (mode == -1) {
            context.getSender().sendMessage("Unknown game mode. Use survival, creative, adventure, or spectator.");
            return;
        }
        if (args.length == 1 && context.getSender().playerId() == null) {
            context.getSender().sendMessage("Usage from the console: gamemode <mode> <player>");
            return;
        }
        var target = args.length == 1 ? self(context) : online(join(args, 1));
        if (target.isEmpty()) {
            context.getSender().sendMessage("That player is not online.");
            return;
        }
        var session = target.get();
        session.changeGameMode(mode, changed -> {
            if (changed) context.getSender().sendMessage(session.identity().displayName() + " is now in " + name + " mode.");
            else context.getSender().sendMessage("That player disconnected.");
        });
    }

    private static void give(CommandContext context) {
        String[] args = context.getArgs();
        var sender = context.getSender();
        if (args.length < 2 || args.length > 4) {
            sender.sendMessage("Usage: /give <player> <item> [count] [potion-id]");
            return;
        }
        String item = args[1].toLowerCase(Locale.ROOT);
        String identifier = item.contains(":") ? item : "minecraft:" + item;
        int materialIndex = ItemRegistry.materialIndex(identifier);
        if (materialIndex < 0) {
            sender.sendMessage("Unsupported item " + identifier + ".");
            return;
        }
        int count = 1;
        int max = ItemRegistry.MATERIALS.get(materialIndex).maxStackSize();
        try {
            if (args.length >= 3) count = Integer.parseInt(args[2]);
        } catch (NumberFormatException ignored) {
            count = 0;
        }
        if (count < 1 || count > max) {
            sender.sendMessage(max == 1 ? "Give this item one at a time." : "Item count must be between 1 and " + max + ".");
            return;
        }
        var target = args[0].equals("@s") ? self(context) : online(args[0]);
        if (target.isEmpty()) {
            sender.sendMessage("That player is not online.");
            return;
        }
        var session = target.get();
        BuildingInventory.Stack variant = null;
        if (args.length == 4) {
            try {
                int id = Integer.parseInt(args[3]);
                if (identifier.equals(Brewing.POTION) && Brewing.supported(id)) variant = Brewing.drink(id);
                if (identifier.equals("minecraft:splash_potion")) {
                    var potion = SplashPotion.byVariant(id);
                    if (potion != null) variant = potion.stack();
                }
            } catch (NumberFormatException ignored) {}
            if (variant == null) {
                var variants = java.util.Arrays.stream(SplashPotion.values())
                        .sorted(java.util.Comparator.comparingInt(potion -> potion.variant))
                        .map(potion -> potion.variant + " " + potion.name().toLowerCase(Locale.ROOT).replace('_', ' '))
                        .collect(java.util.stream.Collectors.joining(", "));
                sender.sendMessage("Potion IDs are " + variants + ". Drinkable bottles also accept 0 water and 4 awkward.");
                return;
            }
        }
        var stack = variant == null ? new BuildingInventory.Stack(materialIndex, count) : variant;
        session.giveItem(stack, granted -> sender.sendMessage(granted
                ? "Gave " + stack.count() + " " + identifier + " to " + session.identity().displayName() + "."
                : "That player cannot receive this item right now."));
    }

    private static void summon(CommandContext context) {
        String[] args = context.getArgs();
        var sender = context.getSender();
        var species = args.length == 0 ? null : MobSpecies.byName(args[0]);
        if ((args.length != 1 && args.length != 4) || species == null) {
            sender.sendMessage("Use /summon <cow|chicken|zombie> [x y z]. The console requires coordinates.");
            return;
        }
        var server = Server.getInstance();
        var playerId = sender.playerId();
        boolean spawned;
        if (args.length == 1) {
            if (playerId == null) {
                sender.sendMessage("Use summon <cow|chicken|zombie> <x> <y> <z> from the console.");
                return;
            }
            spawned = server.getBedrockPlayers().summonNear(species, playerId);
        } else {
            float x;
            float y;
            float z;
            try {
                x = Float.parseFloat(args[1]);
                y = Float.parseFloat(args[2]);
                z = Float.parseFloat(args[3]);
            } catch (NumberFormatException ignored) {
                sender.sendMessage("Coordinates must be numbers.");
                return;
            }
            var world = getCommandWorld(context);
            spawned = world != null && server.getBedrockPlayers().summon(species, world, x, y, z);
        }
        sender.sendMessage(spawned ? "Summoned " + species.name().toLowerCase(Locale.ROOT) + "."
                : "The animal needs clear ground in a loaded chunk and room nearby.");
    }

    private static void setBlock(CommandContext context) {
        var sender = context.getSender();
        String[] args = context.getArgs();
        BlockPosition pos;
        try {
            if (args.length != 4) {
                sender.sendMessage("Usage: /setblock <x> <y> <z> <block>");
                return;
            }
            pos = new BlockPosition(Integer.parseInt(args[0]), Integer.parseInt(args[1]), Integer.parseInt(args[2]));
        } catch (NumberFormatException ignored) {
            sender.sendMessage("Coordinates must be whole numbers.");
            return;
        }
        var world = getCommandWorld(context);
        if (world == null || pos.y() < world.settings().minY() || pos.y() > world.settings().maxY()
                || Math.abs((long) pos.x()) >= 30_000_000 || Math.abs((long) pos.z()) >= 30_000_000) {
            sender.sendMessage("That position is outside the world.");
            return;
        }
        String block = args[3].toLowerCase(Locale.ROOT);
        String id = block.contains(":") ? block : "minecraft:" + block;
        var type = world.blockStates().findType(id);
        if (type.isEmpty()) {
            sender.sendMessage("Unknown block " + id + ".");
            return;
        }
        world.setBlockState(pos.x(), pos.y(), pos.z(), type.get().defaultState());
        sender.sendMessage("Set " + id + " at " + pos.x() + " " + pos.y() + " " + pos.z() + ".");
    }

    private static void operator(CommandContext context, boolean grant) {
        String target = join(context.getArgs(), 0);
        if (target.isBlank()) {
            context.getSender().sendMessage(grant ? "Usage: /op <online player>" : "Usage: /deop <player|xuid>");
            return;
        }
        var server = Server.getInstance();
        var store = server.getOperatorStore();
        var online = online(target);
        if (grant) {
            if (online.isEmpty()) {
                context.getSender().sendMessage("That player must be online to grant operator access.");
                return;
            }
            var identity = online.get().identity();
            boolean added = store.grant(identity);
            server.getBedrockPlayers().refreshOperatorPermissions(identity.xuid());
            context.getSender().sendMessage(identity.displayName() + (added ? " is now an operator." : " is already an operator."));
            return;
        }
        var entries = store.entries();
        var matching = entries.entrySet().stream().filter(entry -> entry.getValue().equalsIgnoreCase(target)).toList();
        String xuid;
        if (entries.containsKey(target)) xuid = target;
        else if (online.isPresent()) xuid = online.get().identity().xuid();
        else if (matching.size() == 1) xuid = matching.getFirst().getKey();
        else {
            context.getSender().sendMessage(matching.isEmpty() ? "No matching operator." : "Several accounts match. Use an XUID from /ops.");
            return;
        }
        if (xuid == null || !store.revoke(xuid)) {
            context.getSender().sendMessage("No matching operator.");
            return;
        }
        server.getBedrockPlayers().refreshOperatorPermissions(xuid);
        context.getSender().sendMessage(entries.get(xuid) + " is no longer an operator.");
    }

    private static void listOperators(CommandContext context) {
        var operators = Server.getInstance().getOperatorStore().entries();
        context.getSender().sendMessage(operators.size() + " operators.");
        operators.entrySet().stream().sorted(java.util.Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .forEach(entry -> context.getSender().sendMessage(entry.getValue() + " (" + entry.getKey() + ")"));
    }

    private static com.jaiden.steorra.api.world.World getCommandWorld(CommandContext context) {
        var server = Server.getInstance();
        var id = context.getSender().playerId();
        if (id == null) return server.getDefaultWorld();
        var player = server.getPlayerManager().find(id).orElse(null);
        return player == null ? null : player.world();
    }

    private static void time(CommandContext context) {
        var world = getCommandWorld(context);
        if (world == null) {
            context.getSender().sendMessage("Your world is unavailable.");
            return;
        }
        String[] args = context.getArgs();
        if (args.length == 0) {
            context.getSender().sendMessage(world.name() + " time " + world.dayTime());
            return;
        }
        try {
            int value = switch (args[0].toLowerCase(Locale.ROOT)) {
                case "day" -> 1000;
                case "night" -> 13000;
                default -> Integer.parseInt(args[0]);
            };
            world.setDayTime(value);
            Server.getInstance().getBedrockPlayers().syncWorldTime();
            context.getSender().sendMessage(world.name() + " time " + world.dayTime());
        } catch (NumberFormatException invalid) {
            context.getSender().sendMessage("Usage: /time <day|night|ticks>");
        }
    }

    private static void weather(CommandContext context) {
        var world = getCommandWorld(context);
        if (world == null) {
            context.getSender().sendMessage("Your world is unavailable.");
            return;
        }
        String[] args = context.getArgs();
        if (world.settings().dimensionId() != 0) {
            context.getSender().sendMessage("Weather is available only in the Overworld.");
            return;
        }
        try {
            if (args.length < 1 || args.length > 2) throw new IllegalArgumentException();
            int seconds = args.length == 2 ? Integer.parseInt(args[1]) : 600;
            if (seconds < 1 || seconds > 86400) throw new IllegalArgumentException();
            var type = com.jaiden.steorra.api.world.World.Weather.valueOf(args[0].toUpperCase(Locale.ROOT));
            world.setWeather(type, seconds * 20);
            Server.getInstance().getBedrockPlayers().syncWorldTime();
            context.getSender().sendMessage(world.name() + " weather " + type.name().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            context.getSender().sendMessage("Usage: /weather <clear|rain|thunder> [1-86400 seconds]");
        }
    }

    private static void world(CommandContext context) {
        var server = Server.getInstance();
        var sender = context.getSender();
        if (context.getArgs().length == 0) {
            sender.sendMessage("Worlds " + String.join(", ", server.getWorldManager().worlds().stream()
                    .map(com.jaiden.steorra.api.world.World::name).toList()));
            return;
        }
        var target = server.getWorldManager().find(context.getArgs()[0]);
        if (target.isEmpty()) {
            sender.sendMessage("Unknown world. Use /world to list worlds.");
            return;
        }
        if (sender.playerId() == null) {
            sender.sendMessage("Use /world <name> in game.");
            return;
        }
        server.getPlayerManager().find(sender.playerId()).ifPresent(player ->
                server.getBedrockPlayers().transferPlayer(player, target.get()).thenAccept(ok -> {
                    if (!ok) sender.sendMessage("World transfer declined.");
                }));
    }

    private static void spawn(CommandContext context) {
        self(context).ifPresentOrElse(BedrockSession::teleportToSpawn,
                () -> context.getSender().sendMessage("Use /spawn in game."));
    }

    private static void broadcast(CommandContext context) {
        String message = join(context.getArgs(), 0);
        if (message.isBlank()) {
            context.getSender().sendMessage("Usage: /say <message>");
            return;
        }
        Server.getInstance().getBedrockPlayers().broadcast("[Server] " + message);
        if (context.getSender().playerId() == null) context.getSender().sendMessage("[Server] " + message);
    }

    private static Optional<BedrockSession> self(CommandContext context) {
        var id = context.getSender().playerId();
        return id == null ? Optional.empty() : Server.getInstance().getBedrockPlayers().findSession(id);
    }

    private static Optional<BedrockSession> online(String name) {
        var server = Server.getInstance();
        return server.getPlayerManager().findByUsername(name).map(SteorraPlayer::uniqueId)
                .flatMap(server.getBedrockPlayers()::findSession);
    }

    private static String join(String[] args, int start) {
        return String.join(" ", Arrays.copyOfRange(args, start, args.length));
    }
}
