package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.item.ItemBuilder;
import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.nbt.IntTag;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Brewing {
    public static final String STAND = "minecraft:brewing_stand";
    public static final String POTION = "minecraft:potion";
    public static final String BOTTLE = "minecraft:glass_bottle";
    public static final int WATER = 0;
    public static final int AWKWARD = 4;

    private record Recipe(int input, String ingredient, int output) {}

    private static final List<Recipe> RECIPES = List.of(
            new Recipe(WATER, "nether_wart", AWKWARD),
            new Recipe(WATER, "fermented_spider_eye", 34),
            new Recipe(AWKWARD, "sugar", 14),
            new Recipe(AWKWARD, "magma_cream", 12),
            new Recipe(AWKWARD, "glistering_melon_slice", 21),
            new Recipe(AWKWARD, "spider_eye", 25),
            new Recipe(AWKWARD, "ghast_tear", 28),
            new Recipe(AWKWARD, "blaze_powder", 31),
            new Recipe(14, "fermented_spider_eye", 17),
            new Recipe(15, "fermented_spider_eye", 18),
            new Recipe(21, "fermented_spider_eye", 23),
            new Recipe(22, "fermented_spider_eye", 24),
            new Recipe(25, "fermented_spider_eye", 23),
            new Recipe(26, "fermented_spider_eye", 23),
            new Recipe(27, "fermented_spider_eye", 24),
            new Recipe(12, "redstone", 13),
            new Recipe(14, "redstone", 15),
            new Recipe(17, "redstone", 18),
            new Recipe(25, "redstone", 26),
            new Recipe(28, "redstone", 29),
            new Recipe(31, "redstone", 32),
            new Recipe(34, "redstone", 35),
            new Recipe(14, "glowstone_dust", 16),
            new Recipe(21, "glowstone_dust", 22),
            new Recipe(23, "glowstone_dust", 24),
            new Recipe(25, "glowstone_dust", 27),
            new Recipe(28, "glowstone_dust", 30),
            new Recipe(31, "glowstone_dust", 33));

    private Brewing() {}

    public static boolean supported(int id) {
        return id == WATER || id == AWKWARD || SplashPotion.byVariant(id) != null;
    }

    public static int variant(ItemMetadata metadata) {
        var tag = metadata.persistentData().value().get(SplashPotion.KEY);
        if (tag == null) return WATER;
        return tag instanceof IntTag id && supported(id.value()) ? id.value() : -1;
    }

    public static Stack drink(int id) {
        if (!supported(id)) throw new IllegalArgumentException("Unsupported potion");
        var builder = ItemBuilder.of(POTION);
        if (id != WATER) builder.persistentData(CompoundTag.builder().putInt(SplashPotion.KEY, id).build());
        return builder.build();
    }

    public static BuildingInventory fillBottle(PlayerInventory inventory) {
        var held = inventory.held();
        if (held.materialIndex() != ItemRegistry.materialIndex(BOTTLE) || !held.metadata().equals(ItemMetadata.EMPTY))
            return null;
        var contents = inventory.contents();
        if (held.count() == 1) return contents.withSlot(inventory.selectedSlot(), drink(WATER));
        var inserted = contents.withSlot(inventory.selectedSlot(), held.withCount(held.count() - 1)).insert(drink(WATER));
        return inserted.remainder().count() == 0 ? inserted.inventory() : null;
    }

    public static List<WorkstationOffer> offers(PlayerInventory inventory) {
        var held = inventory.held();
        if (inventory.contents().cursor().count() != 0 || held.count() != 1) return List.of();
        boolean splash = held.materialIndex() == ItemRegistry.materialIndex(ItemRegistry.SPLASH_POTION_ID);
        int id = variant(held.metadata());
        if (splash) {
            var potion = SplashPotion.from(held.metadata());
            if (potion == null || !held.equals(potion.stack())) return List.of();
            id = potion.variant;
        } else if (id < 0 || !held.equals(drink(id))) return List.of();
        var fueled = WorkstationOffer.consume(inventory.contents(), "minecraft:blaze_powder", 1);
        if (fueled == null) return List.of();
        var choices = new ArrayList<WorkstationOffer>();
        for (var recipe : RECIPES) {
            if (recipe.input == id) add(choices, inventory, fueled, recipe.ingredient, recipe.output, splash);
        }
        if (!splash && SplashPotion.byVariant(id) != null) add(choices, inventory, fueled, "gunpowder", id, true);
        return List.copyOf(choices);
    }

    private static void add(List<WorkstationOffer> choices, PlayerInventory inventory, BuildingInventory fueled,
                            String ingredient, int output, boolean splash) {
        var paid = WorkstationOffer.consume(fueled, "minecraft:" + ingredient, 1);
        if (paid == null) return;
        Stack result;
        String name;
        if (output == AWKWARD && !splash) {
            result = drink(output);
            name = "awkward";
        } else {
            var potion = SplashPotion.byVariant(output);
            if (potion == null) return;
            result = splash ? potion.stack() : drink(output);
            name = potion.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
        int count = 1;
        paid = paid.withSlot(inventory.selectedSlot(), result);
        for (int i = 0; i < BuildingInventory.SIZE && count < 3; i++) {
            if (i != inventory.selectedSlot() && inventory.held().equals(paid.slots().get(i))) {
                paid = paid.withSlot(i, result);
                count++;
            }
        }
        String label = count + " x " + (splash ? "splash " : "") + name + " / " + ingredient.replace('_', ' ');
        choices.add(new WorkstationOffer(label, 0, paid));
    }
}
