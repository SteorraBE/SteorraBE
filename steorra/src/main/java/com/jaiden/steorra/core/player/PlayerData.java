package com.jaiden.steorra.core.player;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record PlayerData(
        UUID uniqueId,
        String username,
        String xuid,
        UUID worldId,
        String worldName,
        float x,
        float y,
        float z,
        float pitch,
        float yaw,
        float headYaw,
        boolean onGround,
        int gameMode,
        long savedAtMillis,
        PlayerInventory inventory,
        int health,
        PlayerHunger hunger,
        PlayerExperience experience,
        List<BuildingInventory.Stack> enderChest,
        Map<String, Integer> effects,
        UUID inventoryReceipt
) {
    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, PlayerInventory inventory, int health,
                      PlayerHunger hunger, PlayerExperience experience, List<BuildingInventory.Stack> enderChest,
                      Map<String, Integer> effects) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround, gameMode,
                savedAtMillis, inventory, health, hunger, experience, enderChest, effects, null);
    }

    public static final int ENDER_SIZE = 27;
    public static final List<BuildingInventory.Stack> EMPTY_ENDER_CHEST =
            java.util.Collections.nCopies(ENDER_SIZE, BuildingInventory.Stack.EMPTY);

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, PlayerInventory inventory, int health,
                      PlayerHunger hunger, PlayerExperience experience) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround,
                gameMode, savedAtMillis, inventory, health, hunger, experience, EMPTY_ENDER_CHEST);
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, PlayerInventory inventory, int health,
                      PlayerHunger hunger, PlayerExperience experience, List<BuildingInventory.Stack> enderChest) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround, gameMode,
                savedAtMillis, inventory, health, hunger, experience, enderChest, Map.of());
    }

    public PlayerData {
        effects = Map.copyOf(effects);
        if (effects.size() > 64 || effects.entrySet().stream().anyMatch(e -> e.getKey().length() > 64 || e.getValue() <= 0))
            throw new IllegalArgumentException("Invalid timed effects");
        Objects.requireNonNull(uniqueId, "uniqueId");
        username = requireText(username, "username", 64);
        xuid = requireLength(Objects.requireNonNullElse(xuid, ""), "xuid", 64);
        Objects.requireNonNull(worldId, "worldId");
        worldName = requireText(worldName, "worldName", 64);
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                || !Float.isFinite(pitch) || !Float.isFinite(yaw) || !Float.isFinite(headYaw)) {
            throw new IllegalArgumentException("Player coordinates and rotation must be finite");
        }
        if (gameMode < 0 || gameMode > 6) throw new IllegalArgumentException("Invalid game mode " + gameMode);
        if (savedAtMillis < 0) throw new IllegalArgumentException("savedAtMillis must not be negative");
        Objects.requireNonNull(inventory, "inventory");
        if (health < 0 || health > SteorraPlayer.MAX_HEALTH) throw new IllegalArgumentException("Invalid player health");
        Objects.requireNonNull(hunger, "hunger");
        Objects.requireNonNull(experience, "experience");
        enderChest = List.copyOf(enderChest);
        if (enderChest.size() != ENDER_SIZE) throw new IllegalArgumentException("Invalid Ender chest");
    }

    public BuildingHotbar hotbar() { return inventory.legacyHotbar(); }
    public BuildingInventory survivalInventory() { return inventory.contents(); }
    public BuildingInventory creativeInventory() { return inventory.contents(); }
    public SurvivalSlots survivalSlots() { return inventory.equipment(); }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, BuildingHotbar hotbar, BuildingInventory creativeInventory,
                      BuildingInventory survivalInventory, int health, PlayerHunger hunger, SurvivalSlots survivalSlots,
                      PlayerExperience experience) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround, gameMode,
                savedAtMillis, new PlayerInventory(hotbar.selectedSlot(), gameMode == 1
                        ? new BuildingInventory(creativeInventory.slots(), survivalInventory.cursor())
                        : survivalInventory, survivalSlots), health, hunger, experience);
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, BuildingHotbar hotbar, BuildingInventory creativeInventory,
                      BuildingInventory survivalInventory, int health, PlayerHunger hunger, SurvivalSlots survivalSlots) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround, gameMode,
                savedAtMillis, hotbar, creativeInventory, survivalInventory, health, hunger, survivalSlots,
                PlayerExperience.EMPTY);
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, BuildingHotbar hotbar, BuildingInventory creativeInventory,
                      BuildingInventory survivalInventory, int health, PlayerHunger hunger) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround,
                gameMode, savedAtMillis, hotbar, creativeInventory, survivalInventory, health, hunger, SurvivalSlots.EMPTY);
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, BuildingHotbar hotbar, BuildingInventory creativeInventory,
                      BuildingInventory survivalInventory, int health) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround,
                gameMode, savedAtMillis, hotbar, creativeInventory, survivalInventory, health, PlayerHunger.FULL);
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, BuildingHotbar hotbar, BuildingInventory creativeInventory,
                      BuildingInventory survivalInventory) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround,
                gameMode, savedAtMillis, hotbar, creativeInventory, survivalInventory, SteorraPlayer.MAX_HEALTH);
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround,
                gameMode, savedAtMillis, BuildingHotbar.starter());
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, BuildingHotbar hotbar) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround,
                gameMode, savedAtMillis, hotbar, BuildingInventory.starter(), BuildingInventory.survivalFromHotbar(hotbar));
    }

    public PlayerData(UUID uniqueId, String username, String xuid, UUID worldId, String worldName,
                      float x, float y, float z, float pitch, float yaw, float headYaw, boolean onGround,
                      int gameMode, long savedAtMillis, BuildingHotbar hotbar, BuildingInventory creativeInventory) {
        this(uniqueId, username, xuid, worldId, worldName, x, y, z, pitch, yaw, headYaw, onGround,
                gameMode, savedAtMillis, hotbar, creativeInventory, BuildingInventory.survivalFromHotbar(hotbar));
    }

    public static PlayerData capture(SteorraPlayer player) {
        return Objects.requireNonNull(player, "player").snapshotData();
    }

    private static String requireText(String value, String field, int maximumLength) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) throw new IllegalArgumentException(field + " cannot be blank");
        return requireLength(value, field, maximumLength);
    }

    private static String requireLength(String value, String field, int maximumLength) {
        if (value.length() > maximumLength) {
            throw new IllegalArgumentException(field + " exceeds " + maximumLength + " characters");
        }
        return value;
    }
}
