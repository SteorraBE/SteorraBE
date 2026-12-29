package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.*;
import com.jaiden.steorra.api.event.PlayerLocation;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;
import com.jaiden.steorra.core.player.SteorraPlayer;
import java.util.List;

import static com.jaiden.steorra.api.command.CommandParameter.*;
import static com.jaiden.steorra.api.command.CommandParameter.Type.*;

final class TeleportCommand extends CommandNode {
    private static final float OFFSET = BedrockProtocol.PLAYER_POSITION_OFFSET;
    private static final CommandParameter WHO = required("player", PLAYER);
    private static final CommandParameter WHERE = required("destination", POSITION);
    private static final CommandParameter TO = required("destinationPlayer", PLAYER);
    private static final CommandParameter OPTIONS = optional("rotationOrFacingOrCheck", TEXT);
    private static final CommandParameter CHECK = required("checkForBlocks", STRING);

    TeleportCommand() {
        super("tp", "Teleport players to another player or position", "steorra.command.tp", "teleport");
    }

    @Override public List<CommandOverload> getOverloads() {
        return List.of(new CommandOverload(WHERE, OPTIONS), new CommandOverload(WHO, WHERE, OPTIONS),
                new CommandOverload(WHO, TO, CHECK), new CommandOverload(WHO, TO), new CommandOverload(TO));
    }

    @Override public String getUsage() {
        return "/tp [player] <destinationPlayer|x y z> [yaw pitch|facing player|facing x y z] [checkForBlocks]";
    }

    private static boolean flag(String value) {
        return "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value);
    }

    private static CommandPosition feet(SteorraPlayer actor) {
        return new CommandPosition(actor.x(), actor.y() - OFFSET, actor.z());
    }

    record Move(SteorraPlayer actor, PlayerLocation location, boolean check) {}

    static List<Move> plan(CommandContext ctx, CommandTargets targets) {
        String who = ctx.argument("player");
        String to = ctx.argument("destinationPlayer");
        String check = ctx.argument("checkForBlocks");
        if (flag(to) && check == null && who != null) {
            check = to;
            to = who;
            who = null;
        }
        if (check != null && !flag(check)) throw new IllegalArgumentException("Expected true or false.");
        var args = ctx.getArgs();
        String[] options = to == null ? java.util.Arrays.copyOfRange(args, who == null ? 3 : 4, args.length)
                : new String[0];
        int end = options.length;
        if (end > 0 && flag(options[end - 1])) check = options[--end];
        boolean facing = end > 0 && options[0].equalsIgnoreCase("facing");
        if (facing ? end != 2 && end != 4 : end > 2)
            throw new IllegalArgumentException("Expected yaw pitch, facing <player>, or facing <x y z>.");
        var destination = to == null ? null : targets.single(to);
        var facingPlayer = facing && end == 2 ? targets.single(options[1]) : null;
        var moves = new java.util.ArrayList<Move>();
        for (var actor : targets.select(who)) {
            var origin = targets.senderPlayer() == null ? actor : targets.senderPlayer();
            var world = destination == null ? origin.world() : destination.world();
            var pos = destination == null
                    ? ctx.position("destination", feet(origin), origin.yaw(), origin.pitch()) : feet(destination);
            float yaw = actor.yaw(), pitch = actor.pitch();
            if (facing) {
                var look = facingPlayer != null ? feet(facingPlayer)
                        : feet(origin).resolve(String.join(" ", options[1], options[2], options[3]), origin.yaw(), origin.pitch());
                double dx = look.x() - pos.x(), dz = look.z() - pos.z();
                yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                pitch = (float) -Math.toDegrees(Math.atan2(look.y() - pos.y(), Math.hypot(dx, dz)));
            } else {
                if (end >= 1) yaw = CommandPosition.value(options[0], origin.yaw());
                if (end == 2) pitch = Math.clamp(CommandPosition.value(options[1], origin.pitch()), -90F, 90F);
            }
            var location = new PlayerLocation(world, pos.x(), pos.y() + OFFSET, pos.z(), yaw % 360F, pitch);
            moves.add(new Move(actor, location, Boolean.parseBoolean(check)));
        }
        return moves;
    }

    @Override public void execute(CommandContext context) {
        var sender = context.getSender();
        try {
            var moves = plan(context, CommandTargets.online(sender));
            for (var move : moves) {
                var player = move.actor();
                var target = move.location();
                Server.getInstance().getBedrockPlayers().findSession(player.uniqueId()).ifPresentOrElse(
                        session -> session.teleportByCommand(player, target, move.check(), ok ->
                                sender.sendMessage(ok ? "Teleported " + player.username() + " to " + target.x() + " "
                                        + (target.y() - OFFSET) + " " + target.z() + "."
                                        : "Teleport declined or destination unavailable for " + player.username() + ".")),
                        () -> sender.sendMessage(player.username() + " disconnected."));
            }
        } catch (NumberFormatException invalid) {
            sender.sendMessage("Usage: " + getUsage());
        } catch (IllegalArgumentException invalid) {
            sender.sendMessage(invalid.getMessage());
        }
    }
}
