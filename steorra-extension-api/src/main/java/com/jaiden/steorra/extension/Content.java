package com.jaiden.steorra.extension;

import java.util.List;
import java.util.function.Function;

public interface Content {
    void item(String id, String baseMaterial, int limit);
    void block(String id, String baseBlock);
    void recipe(String id, String result, int count, List<String> ingredients);
    void blockDrops(String block, Function<Worlds.Position, List<Item>> drops);
    void mobDrops(String species, Function<String, List<Item>> drops);
    void enchantment(String id, Enchantment effect);

    interface Enchantment {
        default int attack(Item weapon, int level, String target, int damage) { return damage; }
        default int defend(Item armor, int level, String cause, int damage) { return damage; }
        default double mining(Item tool, int level, double speed) { return speed; }
        default boolean wear(Item item, int level, boolean wear) { return wear; }
    }
}
