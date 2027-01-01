package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.extension.Item;
import com.jaiden.steorra.extension.Messages;
import com.jaiden.steorra.extension.Worlds;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;

final class Presentation implements Messages {
    private final ExtensionScope scope;
    private final Set<UUID> shown = ConcurrentHashMap.newKeySet();

    Presentation(ExtensionScope scope) {
        this.scope = scope;
        var server = scope.server();
        scope.onClose(() -> shown.forEach(id -> server.sessions.setSidebar(id, null)));
    }

    public void send(UUID id, String message) { scope.server().sessions.sendMessage(id, message); }
    public void broadcast(String message) { scope.server().sessions.broadcast(message); }
    public void sidebar(UUID id, String title, List<String> lines) {
        scope.server().sessions.setSidebar(id, new Sidebar(title, lines));
        shown.add(id);
    }
    public void clear(UUID id) {
        scope.server().sessions.setSidebar(id, null);
        shown.remove(id);
    }
    public CompletionStage<OptionalInt> form(UUID id, String title, String text, List<String> buttons) {
        return scope.show(scope.server().players.find(id).orElseThrow(), new PluginScreen.Form(title, text, buttons));
    }
    public CompletionStage<Selection> chest(UUID id, Worlds.Position position, List<Item> items, boolean readOnly) {
        var p = scope.server().players.find(id).orElseThrow();
        if (!p.world().name().equals(position.world())) throw new IllegalArgumentException("Wrong world");
        var inventory = new CustomInventory(readOnly);
        inventory.replace(items.stream().map(ExtensionValues::stack).toList());
        return scope.show(p, new PluginScreen.Chest(ExtensionValues.block(position), inventory))
                .thenApply(slot -> new Selection(slot, inventory.contents().stream().map(ExtensionValues::item).toList()));
    }
}
