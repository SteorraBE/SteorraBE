package com.jaiden.steorra.extension;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

public interface Contributions {
    <T> void export(Class<T> contract, T service);
    void permission(String node, boolean grantedByDefault);
    default void command(String name, String description, String permission, Consumer<Invocation> action,
                         String... aliases) {
        command(name, description, permission, List.of(), action, aliases);
    }
    void command(String name, String description, String permission, List<List<Parameter>> signatures,
                 Consumer<Invocation> action, String... aliases);
    void joined(Consumer<Players.Player> observer);
    void departed(Consumer<Players.Player> observer);
    void damage(Function<Damage, Verdict> rule);
    void chat(Function<Chat, String> edit);
    void nameTags(NameTags formatter);
    Signals signals();
    EnvironmentRules environmentRules();
    InventoryRules inventoryRules();
    PlayerRules playerRules();
    Content content();

    enum Kind { INTEGER, FLOAT, PLAYER, STRING, POSITION, TEXT }
    record Parameter(String name, Kind kind, boolean optional) {}
    record Invocation(UUID player, String label, List<String> arguments, Map<String, String> named,
                      Consumer<String> reply, Function<String, List<Players.Player>> select) {}
    record Chat(Players.Player player, String text) {}
    record Damage(Players.Player player, String cause, int amount) {}
    sealed interface Verdict {
        record Accept() implements Verdict {}
        record Reject() implements Verdict {}
        record Change(int amount) implements Verdict {
            public Change {
                if (amount < 0) throw new IllegalArgumentException("Negative damage");
            }
        }
    }
    interface NameTags {
        String format(UUID viewer, UUID subject, String username);
    }
}
