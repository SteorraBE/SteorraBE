# Steorra plugin API 1.2

See [World management](phase-2-world-api.md) for persistent plugin worlds, asynchronous operations and lifecycle events.

Use JDK 21. In the distributed plugin kit, open the extracted folder containing `pom.xml` in IntelliJ IDEA as a Maven project. Select JDK 21 and reload Maven. Run `mvn package`. Copy `target/my-plugin-1.0.0.jar` to the server’s `plugins` folder and restart. Run `hello` from the console to verify the version. Run `/hello` in game to open the sample menu.

The kit supplies `com.jaiden.steorra:steorra-api` from its local Maven repository with provided scope. Its Maven version matches the full server build, including any development or beta suffix. Keep the compatibility line `api-version: '1.2'` in plugin.yml. Maven may still need its standard build plugins. The compile JAR contains the Steorra types referenced by public signatures. It excludes server assets and third-party dependencies. Keep Steorra out of your plugin JAR. The server project also builds the compile JAR as the `plugin-api` classifier. Run `python steorra/tools/package-plugin-kit.py` after packaging the server to regenerate the kit.

## Version and dependencies

```yaml
name: Example
version: 1.0.0
api-version: '1.2'
main: example.ExamplePlugin
dependencies: []
optional-dependencies: [Economy]
```

Descriptors are read before plugin classes load. API 1.0 remains supported and is assumed when omitted. Unsupported versions fail before the plugin class is initialized. The compatibility target covers public plugin entry points and existing 1.0 descriptors. Avoid accessing server internals directly.

Dependency names are exact. A missing, failed or cyclic required dependency prevents its consumer from loading. Optional dependencies load first when ordering allows. Optional cycles may leave one side unavailable. Declared providers share classes with their consumers. Compile against the provider separately and use `api.dependency("Economy")` to look up its enabled instance. Avoid referencing optional provider types in mandatory startup code.

## Lifecycle and tasks

Get `var api = getContext();` inside `onLoad` or `onEnable`. Register commands and listeners through this context. Plugins disable in reverse enable order. The context cancels owned futures, removes registrations, closes owned entities and flushes metadata. Use `api.onClose(resource::close)` for additional cleanup. Task cancellation is cooperative. Stop background work when interrupted.

- `api.sync(task)` queues work on the tick thread. `api.later(task, 20)` waits 20 server ticks.
- `api.async(task)` and `api.repeatAsync(task, 20)` use the worker pool. Repeating intervals use 50 ms per tick.
- `api.supplyAsync(callable)` returns a cancellable future with a result or exception. Schedule game changes through `api.sync` or a server action. Never block the tick or network thread waiting for a future.
- `api.data().put("wins." + player.uniqueId(), "5")` stores a string in the plugin’s `metadata.properties`. Use `get`, `remove`, `snapshot` and `flush`. Changes flush on autosave, backup and disable. Keys beginning with `block.` hold block identities.
- `api.permission("example.travel", true)` declares a default grant. Use `api.server().hasPermission(player, "example.travel")` or set a node on a command. Operators and per-account overrides use Steorra’s existing permission rules. The `steorra.` namespace is reserved.

## Screens

```java
var form = new PluginScreen.Form("Travel", "Choose a destination", List.of("Spawn", "Home"));
api.show(player, form).thenAccept(choice -> choice.ifPresent(index ->
        api.server().sendMessage(player.uniqueId(), form.buttons().get(index))));
```

```java
var menu = new CustomInventory(true);
menu.set(4, ItemBuilder.of("minecraft:diamond").name("Rewards").build());
api.show(player, new PluginScreen.Chest(position, menu)).thenAccept(choice ->
        choice.ifPresent(slot -> api.server().sendMessage(player.uniqueId(), "Selected slot " + slot)));
```

A chest view requires a nearby unpaired chest. The 27 slots are separate from its physical contents. Use `true` for a one-click menu and `false` for an editable inventory. Editable transfers use server inventory validation. Share the same inventory object for multiple viewers. Editable contents live in memory and must be saved by the plugin if needed after restart. Form and menu selections return a zero-based index. Dismissal, an unavailable view and closing an editable view return an empty result. Only one plugin screen can be active per player.

## Blocks, items and entities

```java
var ore = api.registerBlock("example:ore", "minecraft:stone");
var item = ore.item().name("Sky ore").build();
api.server().giveItem(player, item);
```

Register each definition once during enable. The block uses the base material’s Bedrock appearance and mechanics. Its plugin identity is stored by world ID and position. Use `ore.matches(world, position)` to distinguish it from ordinary stone. `ore.place(world, position)` places into air within the world border. This is a direct plugin edit, so check your protection rules first. Removal clears the marker. Drops follow base rules unless customized.

```java
api.registerItem("example:token", "minecraft:diamond", 16);
var token = ItemBuilder.of("minecraft:diamond").customId("example:token").name("Token").build();
```

Native item registration uses the server’s generated Bedrock resource pack and placeholder texture. Register before players connect. Restart to change native definitions, which remain fixed for connected clients. Use different IDs for blocks and native items.

```java
var guard = new PluginEntity.Type("example:guard", "minecraft:zombie", 75);
api.spawn(guard, world, 4.5f, 65f, 4.5f).ifPresent(entity -> {
    api.later(() -> entity.move(5.5f, 65f, 4.5f, 90f), 20);
    api.later(entity::close, 1200);
});
```

Spawn and move require supported positions in loaded chunks. Cow, chicken and zombie appearances use the existing actor protocol. Plugins control movement and behavior. Entities support damage, health, identity, state lookup and removal. They are transient and do not inherit vanilla AI, breeding or automatic loot. Arbitrary new client models and textures are outside this API.

## Events

Listen with `api.listen(EventType.class, event -> { ... })`. Player hotbar and game mode changes are cancellable through `PlayerHotbarChangeEvent` and `PlayerGameModeChangeEvent`. Cancelling `PlayerScreenSelectEvent` suppresses the selection result. `CustomBlockEvent` and `PluginLifecycleEvent` report changes after placement or removal and during enable, failure and disable. Existing entity events expose custom identifiers. Listeners run on the dispatching thread.
