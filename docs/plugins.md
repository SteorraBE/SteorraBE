# Writing a Steorra plugin

Build against Java 21. The plugin descriptor belongs at the root of your JAR:

```yaml
name: Example
version: 1.0.0
api-version: '1.2'
main: example.ExamplePlugin
dependencies: []
optional-dependencies: []
```

Names may contain letters, numbers, `_`, and `-`. Dependencies use the exact names from other plugins' descriptors and control enable and disable order. Each plugin JAR goes in the server's `plugins/` directory. Plugin files can be stored in `plugins/<name>/`, available through `getContext().dataFolder()`.

## Import Steorra with Maven

The release workflow publishes the server JAR to GitHub Packages. Use a version listed
under Packages on the Steorra repository. Older GitHub releases may have no Maven package.

You need read access to the package. Set `GITHUB_USER` to your GitHub username and
`GITHUB_PACKAGES_TOKEN` to a personal access token (classic) with `read:packages`.
Add this entry inside `<servers>` in `~/.m2/settings.xml` and keep credentials out of Git.

```xml
<server>
    <id>steorra-github</id>
    <username>${env.GITHUB_USER}</username>
    <password>${env.GITHUB_PACKAGES_TOKEN}</password>
</server>
```

Add this repository inside `<repositories>` in your plugin's `pom.xml`.

```xml
<repository>
    <id>steorra-github</id>
    <url>https://maven.pkg.github.com/steorrabe/SteorraBE</url>
</repository>
```

Add the dependency inside `<dependencies>`. The [starter project](../plugin-starter/pom.xml) includes both entries.

```xml
<dependency>
    <groupId>com.jaiden.steorra</groupId>
    <artifactId>steorra</artifactId>
    <version>0.1.19</version>
    <scope>provided</scope>
</dependency>
```

The server supplies Steorra classes at runtime. Package your plugin classes and `plugin.yml` into your plugin JAR.

For local development, run `./mvnw package` (`.\mvnw.cmd package` on Windows) from the
repository root to build the server and plugins together. Run `./mvnw -pl steorra install`
to make an unpublished server version available to a separate local project.

## Lifecycle and registrations

```java
package example;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.event.PlayerChatEvent;
import com.jaiden.steorra.api.plugin.Plugin;

public final class ExamplePlugin extends Plugin {
    public ExamplePlugin() { super("Example"); }

    @Override
    public void onEnable() {
        var api = getContext();
        api.listen(PlayerChatEvent.class, event -> {
            if (event.message().equalsIgnoreCase("blocked word")) event.setCancelled(true);
        });
        api.command(new CommandNode("who", "Show the player count", "") {
            @Override public void execute(CommandContext context) {
                context.getSender().sendMessage("Online: " + api.server().onlinePlayers().size());
            }
        });
    }
}
```

`PluginContext` owns listeners, commands, and tasks registered through it. The server removes or cancels them after `onDisable()`, including when `onEnable()` fails. The handles returned by `listen()` and `command()` can remove a registration earlier. Commands registered or removed while players are online refresh the Bedrock command list. Plugin disable runs in reverse dependency order.

The context provides `sync(Runnable)`, `async(Runnable)`, and `repeatAsync(Runnable, ticks)`. Each returns a cancellable `Future`; the context cancels outstanding work on disable. Use async work for I/O and avoid blocking event listeners or commands. Player and world changes should run through server controlled actions. Event listeners execute synchronously on the thread handling the event, which may be a network thread.

`PlayerJoinEvent` fires after initialization; `PlayerQuitEvent` fires before removal and save. `PlayerChatEvent` can cancel or change an ordinary chat message. Block and PvP protection events are described in the [README](../README.md).

See [event coverage](events.md) for every event class, its current firing point, and reserved events.

Use `api.server().configureSpawner(world, position, "minecraft:zombie")` on the server thread to set an existing spawner block to zombie, cow, or chicken. It returns `false` when the block, world, or mob type is unsupported. Plugins can cancel each spawn with `SpawnerSpawnEvent`.

Steorra accepts descriptors for APIs `1.0`, `1.1` and `1.2`. Declared dependencies expose their classes and enable before consumers. See the [world lifecycle guide](phase-2-world-api.md) for API 1.2 and the [API 1.1 guide](phase-8-plugin-api.md) for optional dependencies, player screens and persistent data.

## Player sidebars

Use `com.jaiden.steorra.api.plugin.Sidebar` with a nonblank title and up to 15 lines in top-to-bottom order. The server keeps one sidebar per connected player. A new title replaces the whole objective. With the same title, only changed lines are sent. The client may display the numeric scores used for ordering.

```java
var board = new Sidebar("Match", java.util.List.of("Round 2", "Time left 0:45"));
getContext().server().showSidebar(player.uniqueId(), board);
```

Show the board after initialization, such as in a `PlayerJoinEvent` listener. Refresh it when values change. Call `getContext().server().clearSidebar(player.uniqueId())` when the display ends or the plugin is disabled. The session discards its display on disconnect. Use a matching server build with sidebar support.
