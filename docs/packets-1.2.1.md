# Bedrock packet changes in 1.2.1

This patch targets [Bedrock protocol 2259](https://github.com/Mojang/bedrock-protocol-docs/tree/v1.26.70/json).

| Packet | Behavior |
| --- | --- |
| 0x22 BlockPickRequest | Checks reach, sent chunks, inventory state and block mapping. Selects or moves an owned stack. Creative players may also pick a plain block if there is room. Block entity data is never copied. |
| 0xB8 RequestAbility | Accepts boolean flight toggles in creative. Survival and adventure remain grounded. Spectator flight stays enabled. |
| 0x24 PlayerAction and 0x90 PlayerAuthInput | Apply the same flight checks for start and stop actions. |
| 0x133 SetPlayerInventoryOptions | Retains inventory tabs, filtering and layout for the current session. Reconnecting resets these preferences. |
| 0x8A Emote | Checks the actor and duration. Rebuilds the sender identity and flags before relaying to viewers tracking the player in the same world. |
| 0x98 EmoteList | Stores up to six equipped UUIDs and supplies them to new viewers when the player becomes visible. |
| 0x16C PlayerToggleArmorVisibilityRequest | Changes the armor rendering flag for the player and their viewers. Equipment and protection stay unchanged. |
| 0x15F SetPlayerFurnaceOptions | Restores the recipe tab, filter and layout when a regular furnace reopens in this session. Other furnace types are ignored. |
| 0xB0 PlayerStartItemCooldown | Starts a 20-tick ender pearl cooldown after a successful launch. The server enforces it across hotbar slots. |
| 0x5D PlayerSkin and 0x3F PlayerList | Login and live changes support classic 64x32, 64x64 and 128x128 RGBA skins. Steorra generates the skin ID and chooses standard wide or slim geometry. Unsupported persona models use the fallback skin. Custom geometry, capes and animations are omitted. |
| 0x7B LevelSoundEvent | Relays nearby player steps, jumps, swimming, attack sounds and eating during consumption. The server sets the location and identity. Global sounds, targeted effects and unrelated sound names are ignored. |
| 0x1E InventoryTransaction and 0x21 Interact | Checks the current hand, visibility, world, reach and line of sight before player or mob use. Custom NPC opens and entity use reach PlayerInteractEntityEvent. |
| 0x93 ItemStackRequest, 0x94 ItemStackResponse and 0x90 PlayerAuthInput | Take, place, swap and drop use the normal transaction checks for the inventory, hotbar and cursor. Each request commits as a unit. Rejected changes trigger a rate-limited inventory correction. |
| 0x73 NetworkStackLatency | Replies to flagged requests during play with the same timestamp and the flag cleared. Limits replies to four per second. |

The server ignores inbound MovePlayer, UpdateBlock, LevelEvent, SetActorMotion, SetActorLink, SetHealth, SetSpawnPosition and ChangeDimension. Movement comes from PlayerAuthInput. Unknown packet IDs still use the rate-limited diagnostic log.

### Inventory compatibility

StartGame continues to advertise legacy inventory transactions. Stack requests are an additional compatibility path for stacks with no assigned network ID. Nonzero stack IDs, dynamic containers, crafting and creative creation requests are rejected. Crafting and container work continue through the existing transaction path. Unknown action layouts cannot safely be skipped inside a packet, so the server discards that packet and returns an error for the unsupported request.

## Bedrock client checklist

ClientPacketTest exercises packet bytes and simulated sessions. Use real clients to check presentation and input behavior.

1. Pick a block in survival with and without a matching stack. Check the total after reconnecting. Try a full inventory in creative.
2. Double-tap jump in creative, stop flying and switch to survival. Verify the client follows the mode change.
3. Change inventory tabs and filters, close the inventory and reopen it.
4. Equip and play an emote with a second player nearby. Repeat after the viewer comes back into range and after the viewer moves to another world.
5. Toggle armor visibility near a second player. Check both views and confirm the gear stays equipped.
6. Reopen a furnace after changing its filter and recipe tab.
7. Throw an ender pearl and immediately try another stack. Check the cooldown overlay and item count.
8. Join with two classic skins, change one during play and reconnect the viewer. Check slim arms and fallback behavior.
9. Swing and jump near another player, then repeat outside their view.
10. Feed a visible mob and repeat behind a wall. Cancel the interaction in a plugin and verify the food count.
11. Split a stack, swap hotbar slots, drop part of a stack and reconnect. Check both the inventory and the world drop.
