# Steorra gameplay catalog

Steorra targets Bedrock 1.26.70. The [catalog files](../steorra/src/main/resources/bedrock/1.26.70/) use the same [BedrockData revision](https://github.com/axolotl-pm/BedrockData/tree/f02aa5bd4d07417e04e51f51ab0f21a7b6785263) as the bundled palette. The source data is [CC0](https://github.com/axolotl-pm/BedrockData/blob/f02aa5bd4d07417e04e51f51ab0f21a7b6785263/LICENSE).

## Saved items

The first 347 material indices are fixed in `ItemRegistry.LEGACY`. After those, each playable row of `items.tsv` adds a material in file order. **Append new playable rows.** Never sort existing rows. When enabling a protocol-only entry, move its row to the end of the file. Reordering active rows changes what existing inventories, chests and drops load.

Each row carries the vanilla name, signed runtime ID and gameplay definition. All 2,109 vanilla IDs are available through `ItemRegistry.vanillaRuntimeId`. The 854 playable materials include 647 placeable blocks. Entries marked `protocol` are reserved for future mechanics and cannot be used as inventory stacks. Entries marked `legacy` are checked against the original definitions on startup.

## Mining and crafting

`mining.tsv` gives each block's name, hardness, preferred tool and minimum harvest tier. Tier zero allows harvesting by hand. The explicit profiles in `VanillaBlockBreakRegistry` take precedence over the data file.

`recipes.tsv` contains the result, quantity, shape and ordered ingredients. A slash separates rows, an underscore means an empty square, and letters refer to ingredients in order. A dash marks shapeless crafting and F marks a furnace recipe. The loader preserves named recipes and skips equivalent input costs already covered by them. Keep the existing row order to preserve generated recipe identifiers.

The 1,650 crafting recipes include the 1,160 recipes that fit the player grid. The furnace has 127 recipes, including 20 for recycling iron, chainmail and golden equipment into nuggets. These counts cover supported base materials and ordinary single-output recipes. Special NBT transformations, smithing, potion mixing and other workstation mechanics are outside this catalog.

`CraftingRecipe` is now a data-backed class. Existing named constants, `name()`, `valueOf()` and `values()` are available. Plugins using Java enum switches, ordinals or enum collections for this internal type must migrate to recipe names.
