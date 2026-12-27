# Advanced items

## Player inventory

All game modes share one inventory, including the cursor, armor and crafting grids. Use `player.inventory()` for an immutable snapshot, `player.inventory().hotbar()` for the first nine stacks, and `player.heldItem()` for the selected stack. Creative catalogue items remain in the inventory after switching to Survival. Spectator mode retains the items and prevents inventory transactions.

Use `context.server().giveItem(player, stack)` to grant items and refresh the client's inventory. Check the returned remainder before recording a reward as delivered. Changing a snapshot alone has no effect on the player.

The server validates slot and cursor changes together. A cancelled transaction or a change to the player's inventory during an event causes the server to reject the pending edits and refresh the client. World containers stay in world storage.

Version 13 player saves include timed effects and back up format 12 files in `playerdata/before-timed-effects/`. See [travel and rollback](phase-3-travel.md) before upgrading.

Version 12 player saves include a private 27-slot Ender chest alongside the shared inventory. Existing saves start with empty Ender storage. Before upgrading, Steorra backs up version 11 files in `playerdata/before-ender-chest/` and older files in `playerdata/before-shared-inventory/`. Earlier server builds cannot read version 12 saves.

When loading a split save, the server uses the Creative slots for a saved Creative player and the Survival slots otherwise. It preserves the saved cursor, armor, crafting grids and hotbar selection. The legacy Creative and Survival accessors point to the same contents. Vanilla material indices in `ItemRegistry` are persisted, so keep existing entries in order.

## Granting a custom item

Build a custom item from a supported vanilla material, then give it to an online player:

```java
var reward = ItemBuilder.of("minecraft:diamond")
        .customId("factions:season_reward")
        .name("Season reward")
        .lore(List.of("Season 1"))
        .persistentData(CompoundTag.builder().putString("season", "one").build())
        .enchant("minecraft:unbreaking", 3)
        .glow(true)
        .newUniqueId()
        .build();

context.server().giveItem(player, reward).thenAccept(remainder -> {
    // A nonempty remainder did not fit in the active player inventory.
});
```

`ItemBuilder` also accepts custom NBT, custom enchantment names, an unbreakable flag,
custom maximum durability, and a stack size from 1 to 64. A unique instance ID limits the
stack to one. `ItemComparison.sameItem` compares material, damage, and all metadata;
`exactlyEqual` also compares count. `ItemSerialization` encodes a stack for plugin storage.
All stack data is immutable; `withCount`, `withMetadata`, and `wear` return a new stack.

Plugins can replace block or mob drops with `PluginContext.blockDrops(identifier, callback)`
and `PluginContext.mobDrops(identifier, callback)`. Return an empty list to suppress drops.
Registrations are removed when the plugin is disabled. The callback returns built stacks,
including their metadata.

Player saves now use version 10 and world building storage uses format `STI8`. Steorra reads
older player saves and older building storage formats. Saved custom item metadata, including
NBT and instance IDs, is preserved in inventories, chests, furnaces, and ground drops.

Vanilla enchantments use Bedrock item NBT IDs. Steorra currently applies efficiency to mining,
unbreaking to wear, sharpness and smite to melee damage, protection variants to incoming damage,
silk touch and fortune to mining drops, looting to mob drops, and power and infinity to bows.
Lure shortens fishing waits and Luck of the Sea increases treasure chances.
Trident enchantments remain item data until those mechanics exist.

Register a custom enchantment's gameplay callbacks through
`context.enchantment("factions:charged", effect)`. The callback can adjust melee damage,
mining speed, damage received, and item wear. It is removed when the plugin is disabled.

For a distinct Bedrock runtime item ID, register a native item during plugin startup:

```java
context.server().registerNativeItem("factions:token", "minecraft:diamond", 64);
var token = ItemBuilder.of("minecraft:diamond").customId("factions:token").build();
```

Steorra generates `generated-packs/steorra-custom-items.mcpack` with a checkerboard placeholder
icon and serves it during resource pack negotiation. Native IDs are assigned per server start;
saved items use their stable custom ID. Native items inherit their declared vanilla base material
for server behavior. Register the same definitions on each start. Replacing the placeholder icon
and validating pack download, item display, glow, and custom stack sizes requires a real Bedrock client.
