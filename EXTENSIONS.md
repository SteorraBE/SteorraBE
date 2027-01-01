# Writing Steorra 2 extensions

Build with Java 21. Depend on `com.jaiden.steorra:steorra-extension-api` with
`provided` scope and the version of your server release. The workspace reactor
uses the source POM version even when local development builds number the server JAR
automatically. The [starter](extension-starter/src/main/java/com/example/Welcome.java)
compiles without server or Network classes.

## Discovery and ownership

Place a UTF-8 `steorra.yml` at the root of each extension JAR.

```yaml
id: Welcome
entry: com.example.Welcome
version: '1.0.0'
api-version: '2.0'
dependencies: []
optional-dependencies: []
```

Use a unique ID containing letters, digits, underscores or hyphens. Reuse the 1.x
name exactly to retain the data path, custom block metadata and world ownership.
Back up worlds, playerdata, data and plugins before upgrading. Move 1.x JARs out
of the directory. The loader intentionally rejects old descriptors and entry types.

The server scans `plugins/*.jar` in filename order. Required dependencies must
activate first. Missing dependencies, required cycles, duplicate IDs, unsupported
API versions and failed providers prevent affected extensions from starting.
Optional dependencies influence ordering when possible. Use `services.from` to
handle absence. The public API uses major.minor compatibility lines, independent
of extension versions. This server accepts exactly 2.0. Breaking contract changes
require a major increase. Future minor releases must explicitly list compatible lines.

Extensions are **trusted in-process Java code**. The loader and typed services do
not sandbox filesystem access, threads or reflection. Install only code you trust.

## Define, connect and release

Implement `Extension` with a public no-argument constructor. `define` records a
plan. The loader seals and installs it, then invokes the returned activation once.
Acquire only the domains you need. Use `services.own(resource)` for resources that
must close on failure, reload or shutdown. Consumers stop before providers.
Use `/plugins`, `/plugins info Welcome` and `/plugins reload` for operations.
Restart after changing native items or recipes so all clients negotiate the same
pack and recipe IDs. Native runtime IDs freeze before the first connection.

```java
import com.jaiden.steorra.extension.*;

public final class Camp implements Extension {
    public Activation define(Contributions plan) {
        plan.damage(hit -> hit.amount() > 6
                ? new Contributions.Verdict.Change(6)
                : new Contributions.Verdict.Accept());
        plan.playerRules().playerBlockBreak(action -> action.position().y() > 0);
        plan.content().recipe("camp:stone", "minecraft:stone", 1,
                java.util.List.of("minecraft:cobblestone", "minecraft:coal"));
        return services -> {
            var messages = services.use(Messages.class);
            services.use(Tasks.class).after(20, () -> messages.broadcast("Camp is ready"));
        };
    }
}
```

Signals observe snapshots. Rules run in registration order on the originating
gameplay thread, which may be a session loop. Keep callbacks short, including
service implementations. Never wait on a future or perform file I/O there.
Use `Tasks.async` for background work, then `Tasks.next` for gameplay changes.
Completion stages may complete on a worker or session thread. Async cancellation
is cooperative. An extension can have up to 1,024 pending tasks and form responses. Use the quit rule’s afterDisconnect handle to resolve an offline death after logout. Data writes are buffered until flush, checkpoint or close.
World generators can run on chunk workers. Keep them deterministic and thread safe.

Predicates allow on true. Damage rules accept, reject or replace the current
amount. A rejected action stays cancelled. Login rules return a denial message
or null to allow. Chat and command editors return replacement text or null to
cancel. Quit rules return true to drop inventory. Death rules choose whether to
drop inventory and can supply a disconnect message. A throwing rule cancels the
action. Observation failures are logged separately.

## Porting from 1.x

| Former capability | 2.0 contract |
| --- | --- |
| Plugin, load and enable callbacks | Extension.define and its returned Activation |
| Disable, close hooks, registrations | Services.own and automatic per-extension scope |
| Dependency instance access | Contributions.export and Services.from using a shared interface defined by the provider |
| PluginContext.command, aliases and overloads | Contributions.command, Parameter, Kind, Invocation.named and select |
| Permission defaults and live queries | Contributions.permission and Players.permitted |
| Online player references | Players.online and find return snapshots. Use UUIDs for give, transfer, teleport, logout and effect |
| Messaging, name tags and sidebars | Messages.send, broadcast, sidebar, clear and Contributions.nameTags |
| Forms and inventory windows | Messages.form and chest return completion stages. Supply 27 slots including Item.EMPTY and inspect Selection on close |
| Item builder and internal stacks | Item carries metadata, enchantments and optional Base64 little-endian NBT |
| Native items and custom blocks | Content.item and block, Worlds.placeCustom and matches |
| Crafting, drops and enchantments | Content.recipe for shapeless vanilla ingredients, blockDrops, mobDrops and enchantment |
| Entity spawning and movement | Entities.spawn returns an optional owned handle with state, move and close |
| World registration and access | Worlds.create, createCustom, open, adoptLegacy, save, unload, loaded, primary, stored, state, block, setBlock and spawner |
| PluginData and data folder | Storage.get, put, remove, snapshot, flush and directory |
| Sync, delayed, repeating and async work | Tasks.next, after, eachTick, repeatAsync, async and pending |
| EventBus observations | Contributions.joined, departed and signals covering lifecycle, block changes, entities, inventories and ticks |
| Gameplay interception | Contributions.chat, damage, playerRules, inventoryRules and environmentRules |

The package `com.jaiden.steorra.extension` is the supported API. Server-internal
packages are implementation details. Test world generators against copied saves.
Preserve the original generator ID and algorithm when reopening a custom world.
