package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.command.CommandOverload;
import com.jaiden.steorra.api.command.CommandParameter;
import com.jaiden.steorra.api.command.CommandTargets;
import com.jaiden.steorra.api.event.PlayerChatEvent;
import com.jaiden.steorra.api.event.PlayerDamageEvent;
import com.jaiden.steorra.api.event.PlayerJoinEvent;
import com.jaiden.steorra.api.event.PlayerQuitEvent;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.core.CallbackFailure;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.extension.Content;
import com.jaiden.steorra.extension.Contributions;
import com.jaiden.steorra.extension.EnvironmentRules;
import com.jaiden.steorra.extension.InventoryRules;
import com.jaiden.steorra.extension.Item;
import com.jaiden.steorra.extension.PlayerRules;
import com.jaiden.steorra.extension.Players;
import com.jaiden.steorra.extension.Signals;
import com.jaiden.steorra.extension.Worlds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import static com.jaiden.steorra.core.extension.ExtensionValues.player;
import static com.jaiden.steorra.core.extension.ExtensionValues.position;

final class ExtensionPlan implements Contributions, Content {
    private final List<Consumer<ExtensionScope>> registrations = new ArrayList<>();
    private final Map<Class<?>, Object> exports = new HashMap<>();
    private final Map<String, CustomBlock> blocks = new HashMap<>();
    private boolean sealed;

    private void check() {
        if (sealed) throw new IllegalStateException("Definition already installed");
    }

    void add(Consumer<ExtensionScope> action) {
        check();
        registrations.add(action);
    }

    Map<Class<?>, Object> install(ExtensionScope scope) {
        check();
        sealed = true;
        registrations.forEach(action -> action.accept(scope));
        registrations.clear();
        return Map.copyOf(exports);
    }

    Map<String, CustomBlock> blocks() { return Map.copyOf(blocks); }

    public <T> void export(Class<T> type, T service) {
        check();
        if (!type.isInterface() || exports.putIfAbsent(type, type.cast(Objects.requireNonNull(service))) != null)
            throw new IllegalArgumentException("Expected a unique service interface");
    }

    public void permission(String node, boolean granted) { add(c -> c.permission(node, granted)); }

    public void command(String name, String description, String permission,
                        List<List<Parameter>> signatures, Consumer<Invocation> action,
                        String... aliases) {
        var overloads = signatures.stream().map(signature -> new CommandOverload(signature.stream()
                .map(p -> new CommandParameter(p.name(), CommandParameter.Type.valueOf(p.kind().name()),
                        p.optional())).toList())).toList();
        add(c -> c.command(CommandNode.of(name, description, permission, overloads, ctx -> {
            var sender = ctx.getSender();
            action.accept(new Invocation(sender.playerId(), ctx.label(), List.of(ctx.getArgs()), Map.copyOf(ctx.arguments()),
                    sender::sendMessage, selector -> new CommandTargets(sender, List.copyOf(c.server().players.onlinePlayers()),
                            c.server().worlds.defaultWorld()).select(selector).stream().map(ExtensionValues::player).toList()));
        }, aliases)));
    }

    public void joined(Consumer<Players.Player> observer) {
        add(c -> c.listen(PlayerJoinEvent.class, e -> observe(observer, e.player())));
    }

    public void departed(Consumer<Players.Player> observer) {
        add(c -> c.listen(PlayerQuitEvent.class, e -> observe(observer, e.player())));
    }

    private static void observe(Consumer<Players.Player> observer, com.jaiden.steorra.core.player.SteorraPlayer p) {
        try { observer.accept(player(p)); }
        catch (Throwable error) { CallbackFailure.report("Player observer failed", error); }
    }

    public void damage(Function<Damage, Verdict> rule) {
        add(c -> c.listen(PlayerDamageEvent.class, e -> {
            if (e.isCancelled()) return;
            switch (rule.apply(new Damage(player(e.player()), e.cause(), e.damage()))) {
                case Verdict.Reject ignored -> e.setCancelled(true);
                case Verdict.Change change -> e.setDamage(change.amount());
                case Verdict.Accept ignored -> { }
            }
        }));
    }

    public void chat(Function<Chat, String> edit) {
        add(c -> c.listen(PlayerChatEvent.class, e -> {
            if (e.isCancelled()) return;
            String text = edit.apply(new Chat(player(e.player()), e.message()));
            if (text == null) e.setCancelled(true);
            else e.setMessage(text);
        }));
    }

    public void nameTags(NameTags formatter) {
        add(c -> {
            var server = c.server();
            NameTagProvider provider = (viewer, subject, name) ->
                    safe(() -> formatter.format(viewer, subject, name), name);
            if (!server.nameTags.compareAndSet(null, provider))
                throw new IllegalStateException("Another extension owns name tags");
            c.onClose(() -> {
                if (server.nameTags.compareAndSet(provider, null))
                    server.sessions.setNameTags(NameTagProvider.DEFAULT);
            });
            server.sessions.setNameTags(provider);
        });
    }

    public Signals signals() { return new SignalsAdapter(this); }
    public EnvironmentRules environmentRules() { return new EnvironmentRulesAdapter(this); }
    public InventoryRules inventoryRules() { return new InventoryRulesAdapter(this); }
    public PlayerRules playerRules() { return new PlayerRulesAdapter(this); }
    public Content content() { return this; }
    public void item(String id, String base, int limit) { add(c -> c.registerItem(id, base, limit)); }
    public void block(String id, String base) { add(c -> blocks.put(id, c.registerBlock(id, base))); }

    public void recipe(String id, String result, int count, List<String> ingredients) {
        var inputs = List.copyOf(ingredients);
        add(c -> {
            ExtensionScope.checkId(id);
            c.own(CraftingRecipe.register(id, result, count, inputs));
        });
    }

    public void blockDrops(String id, Function<Worlds.Position, List<Item>> drops) {
        add(c -> c.blockDrops(id, change -> safe(() -> drops.apply(position(change.world().name(),
                change.position())).stream().map(ExtensionValues::stack).toList(), List.of())));
    }

    public void mobDrops(String id, Function<String, List<Item>> drops) {
        add(c -> c.mobDrops(id, (world, species) -> safe(() -> drops.apply(world.name()).stream()
                .map(ExtensionValues::stack).toList(), List.of())));
    }

    private static <T> T safe(Supplier<T> call, T fallback) {
        try { return Objects.requireNonNull(call.get()); }
        catch (Throwable error) {
            CallbackFailure.report("Content callback failed", error);
            return fallback;
        }
    }

    public void enchantment(String id, Enchantment effect) {
        add(c -> c.enchantment(id, new EnchantmentRegistry.Effect() {
            public int attackDamage(Stack s, int level, String target, int damage) {
                return safe(() -> effect.attack(ExtensionValues.item(s), level, target, damage), damage);
            }
            public int damageTaken(Stack s, int level, String cause, int damage) {
                return safe(() -> effect.defend(ExtensionValues.item(s), level, cause, damage), damage);
            }
            public double miningSpeed(Stack s, int level, double speed) {
                return safe(() -> effect.mining(ExtensionValues.item(s), level, speed), speed);
            }
            public boolean wear(Stack s, int level, boolean wear) {
                return safe(() -> effect.wear(ExtensionValues.item(s), level, wear), wear);
            }
        }));
    }
}
