package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.gameplay.Brewing;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.api.block.BlockStateRegistry;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockBlockRuntimeRegistry;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.api.item.NativeItemRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

final class BedrockItems {
    private static final int RECIPES_PER_PACKET = 128;
    private static final int RECIPE_BATCH_BUDGET = 9600;
    private static final Map<BedrockBlockRuntimeRegistry, Map<BlockStateRegistry, List<byte[]>>> RECIPES = new WeakHashMap<>();

    private BedrockItems() {}

    private static volatile List<CraftingRecipe> source;
    private static volatile List<CraftingRecipe> ordered;

    static List<CraftingRecipe> networkRecipes() {
        var current = CraftingRecipe.recipes(CraftingRecipe.Station.TABLE);
        if (source != current) refresh();
        return ordered;
    }

    private static synchronized void refresh() {
        var current = CraftingRecipe.recipes(CraftingRecipe.Station.TABLE);
        if (source == current) return;
        RECIPES.clear();
        ordered = current.stream().sorted(java.util.Comparator.comparing(CraftingRecipe::shapeless)).toList();
        source = current;
    }

    static synchronized List<byte[]> craftingBatches(World world, BedrockBlockRuntimeRegistry runtimeIds) {
        var catalog = networkRecipes();
        var batches = RECIPES.computeIfAbsent(runtimeIds, ignored -> new WeakHashMap<>());
        return batches.computeIfAbsent(world.blockStates(), ignored -> {
            var recipes = catalog.stream().map(recipe ->
                    new BedrockInventory.Recipe(recipe.name().contains(":") ? recipe.name()
                            : "steorra:" + recipe.name().toLowerCase(Locale.ROOT),
                            recipe.shapeless() ? 0 : recipe.pattern().getFirst().length(),
                            recipe.pattern().size(), recipe.descriptors(),
                            BedrockBuilding.stack(world, recipe.output(), runtimeIds))).toList();
            var pages = new ArrayList<byte[]>();
            for (int start = 0; start < recipes.size(); start += RECIPES_PER_PACKET) {
                encodeRecipes(pages, recipes, start, Math.min(start + RECIPES_PER_PACKET, recipes.size()));
            }
            return List.copyOf(pages);
        });
    }

    private static void encodeRecipes(List<byte[]> pages, List<BedrockInventory.Recipe> recipes, int start, int end) {
        var packet = new BedrockInventory.CraftingData(recipes.subList(start, end), start + 1);
        byte[] batch = BedrockBatch.encode(packet, true);
        if (batch.length <= RECIPE_BATCH_BUDGET || end - start <= 1) {
            pages.add(batch);
            return;
        }
        int middle = start + (end - start) / 2;
        encodeRecipes(pages, recipes, start, middle);
        encodeRecipes(pages, recipes, middle, end);
    }

    static List<BedrockInventory.ItemStack> catalogue(World world, BedrockBlockRuntimeRegistry runtimeIds) {
        var items = new ArrayList<BedrockInventory.ItemStack>();
        for (int index = 0; index < ItemRegistry.MATERIALS.size(); index++) {
            var item = BedrockBuilding.stack(world, new BuildingInventory.Stack(index, 1), runtimeIds);
            if (item.itemId() != 0) items.add(item);
        }
        items.add(BedrockBuilding.stack(world, Brewing.drink(Brewing.AWKWARD), runtimeIds));
        for (var potion : SplashPotion.values()) {
            items.add(BedrockBuilding.stack(world, Brewing.drink(potion.variant), runtimeIds));
            if (potion != SplashPotion.HEALING_II) items.add(BedrockBuilding.stack(world, potion.stack(), runtimeIds));
        }
        return items;
    }

    static BuildingInventory.Stack resolve(World world, BedrockInventory.ItemStack item,
                                                   BedrockBlockRuntimeRegistry runtimeIds) {
        if (item.itemId() == 0) return item.count() == 0 ? BuildingInventory.Stack.EMPTY : null;
        if (item.itemId() == ItemRegistry.POTION_ID) {
            if (!Brewing.supported(item.metadata()) || item.count() != 1 || item.damage() != 0 || item.blockRuntimeId() != 0)
                return null;
            if (ItemPackets.metadata(item).equals(com.jaiden.steorra.api.item.ItemMetadata.EMPTY)) return Brewing.drink(item.metadata());
            if (Brewing.variant(ItemPackets.metadata(item)) != item.metadata()) return null;
        } else if (item.itemId() == ItemRegistry.SPLASH_POTION_ID) {
            var potion = SplashPotion.byVariant(item.metadata());
            if (potion == null || item.count() != 1 || item.damage() != 0 || item.blockRuntimeId() != 0) return null;
            if (ItemPackets.metadata(item).equals(com.jaiden.steorra.api.item.ItemMetadata.EMPTY)) return potion.stack();
            if (SplashPotion.from(ItemPackets.metadata(item)) != potion) return null;
        } else if (item.count() <= 0 || item.count() > ItemRegistry.STACK_SIZE || item.metadata() != 0) return null;
        var nativeItem = NativeItemRegistry.global().find(item.itemId());
        if (nativeItem != null && !nativeItem.identifier().equals(ItemPackets.metadata(item).customId())) return null;
        int i = nativeItem == null ? ItemRegistry.materialIndex(item.itemId()) : nativeItem.baseMaterialIndex();
        if (i < 0 || item.damage() < 0) return null;
        BuildingInventory.Stack stack;
        try {
            var metadata = ItemPackets.metadata(item);
            int damage = metadata.durability(ItemRegistry.MATERIALS.get(i).maxDurability()) > 0 ? item.damage() : 0;
            stack = new BuildingInventory.Stack(i, item.count(), damage, metadata);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        var canonical = BedrockBuilding.stack(world, stack, runtimeIds);
        return canonical.itemId() != 0
                && (item.blockRuntimeId() == 0 || canonical.blockRuntimeId() == item.blockRuntimeId()) ? stack : null;
    }
}
