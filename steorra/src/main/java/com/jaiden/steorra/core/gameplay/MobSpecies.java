package com.jaiden.steorra.core.gameplay;

public enum MobSpecies {
    COW("minecraft:cow", 11, 0.9F, 1.4F, 10, WheatFarming.WHEAT_ITEM_ID),
    CHICKEN("minecraft:chicken", 10, 0.6F, 0.8F, 4, WheatFarming.SEED_ITEM_ID),
    ENDER_DRAGON("minecraft:ender_dragon", 53, 8F, 4F, 200, 0),
    ZOMBIE("minecraft:zombie", 32, 0.6F, 1.9F, 20, 0);

    private final String identifier;
    private final int actorId;
    private final float width;
    private final float height;
    private final int health;
    private final int foodId;

    MobSpecies(String identifier, int actorId, float width, float height, int health, int foodId) {
        this.identifier = identifier;
        this.actorId = actorId;
        this.width = width;
        this.height = height;
        this.health = health;
        this.foodId = foodId;
    }

    public String identifier() { return identifier; }
    public int actorId() { return actorId; }
    public float width() { return width; }
    public float height() { return height; }
    public int health() { return health; }
    public int foodId() { return foodId; }
    public boolean hostile() { return this == ZOMBIE || this == ENDER_DRAGON; }

    public static boolean isFeedItem(int itemId) {
        return itemId == COW.foodId || itemId == CHICKEN.foodId;
    }

    public static MobSpecies byName(String name) {
        String full = name.contains(":") ? name : "minecraft:" + name;
        for (var species : values()) {
            if (species.identifier.equalsIgnoreCase(full)) return species;
        }
        return null;
    }

    static MobSpecies byActorId(int id) {
        for (var species : values()) {
            if (species.actorId == id) return species;
        }
        return null;
    }
}
