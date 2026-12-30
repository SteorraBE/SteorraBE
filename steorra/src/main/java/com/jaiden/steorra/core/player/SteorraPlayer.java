package com.jaiden.steorra.core.player;

import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.core.gameplay.block.MiningTool;
import com.jaiden.steorra.core.gameplay.ActivePotion;
import com.jaiden.steorra.core.gameplay.SplashPotion;

import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.gameplay.Bucket;
import com.jaiden.steorra.core.gameplay.FluidFlow;
import com.jaiden.steorra.core.gameplay.Crop;
import com.jaiden.steorra.core.gameplay.WheatFarming;
import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;

import java.net.InetSocketAddress;
import java.util.Objects;
import java.util.List;
import java.util.UUID;

public final class SteorraPlayer {
    public static final int MAX_HEALTH = 20;
    private static final float[] STANDING_SURFACE_OFFSETS = {0, 0.0625F, 0.5F, 0.875F, 0.9375F};
    private final UUID uniqueId;
    private final String username;
    private final String xuid;
    private final InetSocketAddress remoteAddress;
    private final long entityUniqueId;
    private final long entityRuntimeId;
    private volatile World world;
    private float x;
    private float y;
    private float z;
    private float pitch;
    private float yaw;
    private float headYaw;
    private boolean onGround;
    private int gameMode;
    private volatile int health = MAX_HEALTH;
    private volatile long damageSequence;
    private volatile PlayerHunger hunger = PlayerHunger.FULL;
    private Integer worldGameMode;
    private PlayerInventory inventory = PlayerInventory.starter();
    private UUID inventoryReceipt;
    private final com.jaiden.steorra.api.player.TemporaryEffects temporary = new com.jaiden.steorra.api.player.TemporaryEffects();
    public com.jaiden.steorra.api.player.TemporaryEffects temporaryEffects() { return temporary; }

    public synchronized UUID inventoryReceipt() { return inventoryReceipt; }

    synchronized boolean commitInventoryReceipt(PlayerManager manager, PlayerDataStore store,
                                                PlayerInventory expected, BuildingInventory contents, UUID receipt) {
        if (closed() || manager.find(uniqueId).orElse(null) != this
                || inventory != expected || receipt.equals(inventoryReceipt)) return false;
        var next = expected.withContents(contents);
        var data = snapshotData(next, receipt);
        store.commit(data);
        inventory = next;
        inventoryReceipt = receipt;
        return true;
    }
    private java.util.List<BuildingInventory.Stack> enderChest = PlayerData.EMPTY_ENDER_CHEST;
    private PlayerExperience experience = PlayerExperience.EMPTY;
    private boolean mendingUpdate;
    private long inputTick;
    private boolean initialized;
    private boolean closed;

    public SteorraPlayer(UUID uniqueId,
                         String username,
                         String xuid,
                         InetSocketAddress remoteAddress,
                         long entityUniqueId,
                         long entityRuntimeId,
                         World world) {
        this.uniqueId = Objects.requireNonNull(uniqueId, "uniqueId");
        this.username = requireText(username, "username");
        this.xuid = Objects.requireNonNullElse(xuid, "");
        this.remoteAddress = Objects.requireNonNull(remoteAddress, "remoteAddress");
        if (entityUniqueId <= 0 || entityRuntimeId <= 0) {
            throw new IllegalArgumentException("Entity IDs must be positive");
        }
        this.entityUniqueId = entityUniqueId;
        this.entityRuntimeId = entityRuntimeId;
        this.world = Objects.requireNonNull(world, "world");
        resetToSpawn();
    }

    public UUID uniqueId() { return uniqueId; }
    public String username() { return username; }
    public String xuid() { return xuid; }
    public InetSocketAddress remoteAddress() { return remoteAddress; }
    public long entityUniqueId() { return entityUniqueId; }
    public long entityRuntimeId() { return entityRuntimeId; }
    public World world() { return world; }

    private static final SplashPotion[] POTIONS = SplashPotion.values();
    private final int[] durations = new int[POTIONS.length];

    public synchronized void captureEffects(java.util.Collection<ActivePotion> effects) {
        java.util.Arrays.fill(durations, 0);
        for (var effect : effects) effect.snapshot(durations);
    }

    public synchronized java.util.Map<String, Integer> timedEffects() {
        if (!alive()) return java.util.Map.of();
        var result = new java.util.HashMap<String, Integer>();
        for (var potion : POTIONS) {
            int ticks = durations[potion.ordinal()];
            if (ticks > 0) result.put(potion.name(), ticks);
        }
        return java.util.Map.copyOf(result);
    }

    synchronized PlayerData snapshotData() {
        return snapshotData(inventory, inventoryReceipt);
    }

    private PlayerData snapshotData(PlayerInventory contents, UUID receipt) {
        return new PlayerData(uniqueId(), username(), xuid(), world.id(), world.name(),
                x(), y(), z(), pitch(), yaw(), headYaw(), onGround(), savedGameMode(),
                System.currentTimeMillis(), contents, health(), hunger(), experience(), enderChest(), timedEffects(), receipt);
    }

    synchronized void saveIfOpen(PlayerDataStore store) {
        if (!closed()) store.save(snapshotData());
    }

    public record DeathLoot(float x, float z, List<BuildingInventory.Stack> items) {}

    public synchronized DeathLoot takeDeathLoot(World expectedWorld) {
        if (world == null || world != expectedWorld || world.closed() || closed() || alive() || !takesSurvivalDamage()) return null;
        var snapshot = inventory();
        var items = snapshot.survivalContents();
        if (items.isEmpty() || !commitInventory(snapshot, gameMode(), BuildingInventory.empty(), SurvivalSlots.EMPTY))
            return null;
        return new DeathLoot(x(), z(), items);
    }

    public float x() { return x; }
    public float y() { return y; }
    public float z() { return z; }
    public float pitch() { return pitch; }
    public float yaw() { return yaw; }
    public float headYaw() { return headYaw; }
    public boolean onGround() { return onGround; }
    public int gameMode() { return worldGameMode == null ? gameMode : worldGameMode; }
    public int health() { return health; }
    public long damageSequence() { return damageSequence; }
    public PlayerHunger hunger() { return hunger; }
    public boolean alive() { return health != 0; }
    public boolean takesSurvivalDamage() {
        return isSurvivalOrAdventure(gameMode());
    }

    public static boolean isSurvivalOrAdventure(int mode) {
        return mode == 0 || mode == 2 || mode == 5;
    }

    public synchronized boolean damage(int amount) {
        ensureOpen();
        if (amount <= 0 || health == 0 || !takesSurvivalDamage()) return false;
        health = Math.max(0, health - amount);
        damageSequence++;
        return true;
    }

    public synchronized boolean heal(int amount) {
        ensureOpen();
        if (amount <= 0 || health == 0 || health >= MAX_HEALTH) return false;
        health += Math.min(amount, MAX_HEALTH - health);
        return true;
    }

    public synchronized void restoreFullHealth() {
        ensureOpen();
        health = MAX_HEALTH;
    }

    synchronized void restoreHealth(int savedHealth) { health = savedHealth; }

    synchronized void restoreHunger(PlayerHunger savedHunger) { hunger = savedHunger; }

    public synchronized void resetHunger() { hunger = PlayerHunger.FULL; }

    public synchronized void exert(float amount) {
        if (amount > 0 && Float.isFinite(amount) && takesSurvivalDamage() && alive()) hunger = hunger.exert(amount);
    }

    public synchronized boolean regenerateFromFood() {
        if (!takesSurvivalDamage() || !alive() || health >= MAX_HEALTH || hunger.food() < 18) return false;
        health++;
        hunger = hunger.exert(6);
        return true;
    }

    public synchronized boolean eatSelectedFood(int slot, int itemId) {
        if (!takesSurvivalDamage() || !alive() || slot != inventory.selectedSlot()) return false;
        var stack = inventory.held();
        if (stack.count() == 0) return false;
        var item = ItemRegistry.MATERIALS.get(stack.materialIndex());
        if (!item.edible() || item.itemId() != itemId
                || (!item.alwaysEdible() && hunger.food() >= PlayerHunger.MAX_FOOD)) return false;
        setActiveInventory(inventory.contents().withSlot(slot, stack.withCount(stack.count() - 1)));
        hunger = hunger.eat(item.nutrition(), item.saturation());
        return true;
    }
    int savedGameMode() { return gameMode; }
    public synchronized PlayerInventory inventory() { return inventory; }
    public synchronized int selectedSlot() { return inventory.selectedSlot(); }
    public synchronized BuildingInventory activeInventory() { return inventory.contents(); }
    public synchronized BuildingInventory.Stack heldItem() { return inventory.held(); }

    public synchronized BuildingHotbar hotbar() { return inventory.legacyHotbar(); }
    public synchronized BuildingInventory creativeInventory() { return inventory.contents(); }
    public synchronized BuildingInventory survivalInventory() { return inventory.contents(); }
    public synchronized SurvivalSlots survivalSlots() { return inventory.equipment(); }

    public synchronized void setSurvivalSlots(SurvivalSlots slots) {
        inventory = new PlayerInventory(inventory.selectedSlot(), inventory.contents(), slots);
    }

    public synchronized void setActiveInventory(BuildingInventory contents) {
        ensureOpen();
        inventory = inventory.withContents(contents);
    }

    public synchronized BuildingInventory.Stack insertItem(BuildingInventory.Stack stack, boolean requireAll) {
        ensureOpen();
        var result = activeInventory().insert(stack);
        if (requireAll && result.remainder().count() != 0) return stack;
        if (!result.remainder().equals(stack)) setActiveInventory(result.inventory());
        return result.remainder();
    }

    public synchronized java.util.List<BuildingInventory.Stack> enderChest() { return enderChest; }

    public synchronized boolean commitEnderChest(PlayerInventory expected, int mode, BuildingInventory contents,
                                                 SurvivalSlots owned, java.util.List<BuildingInventory.Stack> previous,
                                                 java.util.List<BuildingInventory.Stack> next) {
        if (previous != enderChest || next.size() != PlayerData.ENDER_SIZE) return false;
        var slots = java.util.List.copyOf(next);
        if (!commitInventory(expected, mode, contents, owned)) return false;
        enderChest = slots;
        return true;
    }

    public synchronized boolean commitInventory(PlayerInventory expected, int mode,
                                                BuildingInventory contents, SurvivalSlots owned) {
        ensureOpen();
        if (inventory != expected || gameMode() != mode) return false;
        inventory = new PlayerInventory(inventory.selectedSlot(), contents, owned);
        return true;
    }

    public synchronized boolean commitWorkstation(PlayerInventory expected, BuildingInventory updated, int levels) {
        if (!takesSurvivalDamage()) return false;
        return commitWorkstation(expected, gameMode(), updated, expected.equipment(), levels, levels);
    }

    public synchronized boolean commitWorkstation(PlayerInventory expected, int mode, BuildingInventory updated,
                                                   SurvivalSlots equipment, int required, int levels) {
        ensureOpen();
        if (!alive() || gameMode() != mode || inventory != expected || levels < 0 || required < levels
                || mode != 1 && (!takesSurvivalDamage() || experience.level() < required)) return false;
        var remaining = mode == 1 ? experience : experience.spendLevels(levels);
        inventory = new PlayerInventory(expected.selectedSlot(), updated, equipment);
        experience = remaining;
        return true;
    }

    public synchronized PlayerExperience experience() { return experience; }

    synchronized void restoreExperience(PlayerExperience saved) {
        experience = Objects.requireNonNull(saved, "saved");
    }

    public synchronized boolean awardExperience(int points) {
        if (!alive() || !takesSurvivalDamage() || points <= 0) return false;
        int remaining = points;
        var armor = inventory.equipment().armor();
        int start = java.util.concurrent.ThreadLocalRandom.current().nextInt(armor.size() + 1);
        for (int i = 0; i <= armor.size() && remaining > 0; i++) {
            int slot = (start + i) % (armor.size() + 1);
            boolean hand = slot == armor.size();
            var item = hand ? inventory.held() : armor.get(slot);
            if (item.damage() == 0 || EnchantmentRegistry.level(item, "mending") == 0)
                continue;
            int repair = (int) Math.min(item.damage(), 2L * remaining);
            var repaired = new BuildingInventory.Stack(item.materialIndex(), item.count(), item.damage() - repair, item.metadata());
            if (hand) {
                inventory = inventory.withContents(inventory.contents().withSlot(inventory.selectedSlot(), repaired));
            } else {
                var updated = new java.util.ArrayList<>(armor);
                updated.set(slot, repaired);
                var owned = inventory.equipment();
                inventory = new PlayerInventory(inventory.selectedSlot(), inventory.contents(),
                        new SurvivalSlots(updated, owned.handGrid(), owned.tableGrid()));
                armor = inventory.equipment().armor();
            }
            remaining -= Math.ceilDiv(repair, 2);
            mendingUpdate = true;
        }
        PlayerExperience next = remaining == 0 ? experience : experience.add(remaining);
        if (next == experience && remaining == points) return false;
        experience = next;
        return true;
    }

    public synchronized boolean takeMendingUpdate() {
        boolean pending = mendingUpdate;
        mendingUpdate = false;
        return pending;
    }

    public long inputTick() { return inputTick; }
    public boolean initialized() { return initialized; }
    public boolean closed() { return closed; }

    public int chunkX() {
        return Math.floorDiv((int) Math.floor(x), 16);
    }

    public int chunkZ() {
        return Math.floorDiv((int) Math.floor(z), 16);
    }

    public synchronized void updateInput(float x,
                            float y,
                            float z,
                            float pitch,
                            float yaw,
                            float headYaw,
                            boolean onGround,
                            long inputTick) {
        ensureOpen();
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                || !Float.isFinite(pitch) || !Float.isFinite(yaw) || !Float.isFinite(headYaw)) {
            throw new IllegalArgumentException("Player movement must be finite");
        }
        this.x = x;
        this.y = y;
        this.z = z;
        this.pitch = pitch;
        this.yaw = yaw;
        this.headYaw = headYaw;
        this.onGround = onGround;
        this.inputTick = inputTick;
    }

    public synchronized void moveToWorld(World world) {
        ensureOpen();
        this.world = Objects.requireNonNull(world, "world");
        this.pitch = 0.0F;
        this.yaw = 0.0F;
        this.headYaw = 0.0F;
        resetToSpawn();
    }

    public synchronized void moveToWorld(World destination, BlockPosition landing, long tick) {
        ensureOpen();
        if (!tryMoveToWorld(destination, landing, tick)) moveToWorld(destination);
    }

    public synchronized boolean tryTeleport(com.jaiden.steorra.api.event.PlayerLocation target, boolean checkBlocks) {
        var destination = target.world();
        float feet = target.y() - BedrockProtocol.PLAYER_POSITION_OFFSET;
        if (closed() || !alive() || destination.closed() || !PlayerCollision.insideHorizontalBounds(target.x(), target.z())
                || !destination.rules().containsPlayer(target.x(), target.z())
                || feet < destination.settings().minY() || feet >= destination.settings().maxY() + 1
                || checkBlocks && PlayerCollision.collides(destination, target.x(), feet, target.z(), PlayerCollision.STANDING_HEIGHT))
            return false;
        boolean grounded = PlayerCollision.grounded(destination, target.x(), feet, target.z());
        world = destination;
        updateInput(target.x(), target.y(), target.z(), target.pitch(), target.yaw(), target.yaw(), grounded, inputTick());
        return true;
    }

    public synchronized boolean tryMoveToWorld(World destination, BlockPosition landing, long tick) {
        if (closed() || !alive() || !PlayerCollision.safeLanding(destination, landing)) return false;
        world = destination;
        updateInput(landing.x() + 0.5F, landing.y() + BedrockProtocol.PLAYER_POSITION_OFFSET,
                landing.z() + 0.5F, pitch, yaw, headYaw, true, tick);
        return true;
    }

    public synchronized void prepareJoinPosition() {
        ensureOpen();
        if (!alive()) {
            resetToSpawn();
            restoreFullHealth();
            resetHunger();
        }
        float feetY = y - BedrockProtocol.PLAYER_POSITION_OFFSET;
        if (!PlayerCollision.insideHorizontalBounds(x, z) || !world.rules().containsPlayer(x, z)) {
            resetToSpawn();
        } else if (gameMode() == 6) {
            onGround = false;
        } else if (PlayerCollision.safeStanding(world, x, feetY, z) || savedPositionHasSupport(feetY)) {
            onGround = true;
        } else {
            var nearby = findGround(x, feetY, z, 8);
            if (nearby == null) resetToSpawn();
            else applyPosition(nearby);
        }
    }

    private boolean savedPositionHasSupport(float feetY) {
        return onGround && PlayerCollision.hasUnmodeledSupport(world, x, feetY, z)
                && !PlayerCollision.collides(world, x, feetY, z, PlayerCollision.STANDING_HEIGHT)
                && !PlayerCollision.inWater(world, x, feetY + 0.1, z);
    }

    public record SpawnPosition(float x, float y, float z, boolean grounded) {}

    private void resetToSpawn() {
        applyPosition(spawnPosition());
    }

    private void applyPosition(SpawnPosition position) {
        x = position.x();
        y = position.y();
        z = position.z();
        onGround = position.grounded();
    }

    public synchronized SpawnPosition spawnPosition() {
        BlockPosition spawn = world.spawn();
        float centerX = spawn.x() + 0.5F;
        float centerZ = spawn.z() + 0.5F;
        var center = findGround(centerX, spawn.y(), centerZ, world.settings().height());
        if (center != null) return center;
        for (int radius = 1; radius <= 2; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    if (!world.rules().containsPlayer(centerX + dx, centerZ + dz)) continue;
                    var nearby = findGround(centerX + dx, spawn.y(), centerZ + dz, 8);
                    if (nearby != null) return nearby;
                }
            }
        }
        return new SpawnPosition(centerX, spawn.y() + BedrockProtocol.PLAYER_POSITION_OFFSET, centerZ, false);
    }

    private SpawnPosition findGround(float targetX, float targetFeetY, float targetZ, int range) {
        if (!PlayerCollision.insideHorizontalBounds(targetX, targetZ)) return null;
        int minY = world.settings().minY();
        int maxY = world.settings().maxY() + 1;
        int start = Math.clamp((int) Math.floor(targetFeetY), minY, maxY);
        for (int offset = 0; offset <= range; offset++) {
            int lower = start - offset;
            int higher = start + offset;
            if (lower < minY && higher > maxY) break;
            if (lower >= minY) {
                var below = standingPosition(targetX, lower, targetZ);
                if (below != null) return below;
            }
            if (offset != 0 && higher <= maxY) {
                var above = standingPosition(targetX, higher, targetZ);
                if (above != null) return above;
            }
        }
        return null;
    }

    private SpawnPosition standingPosition(float targetX, int blockY, float targetZ) {
        for (float offset : STANDING_SURFACE_OFFSETS) {
            float feetY = blockY + offset;
            if (PlayerCollision.safeStanding(world, targetX, feetY, targetZ))
                return new SpawnPosition(targetX, feetY + BedrockProtocol.PLAYER_POSITION_OFFSET, targetZ, true);
        }
        return null;
    }

    public synchronized void restore(PlayerData data, World world) {
        ensureOpen();
        Objects.requireNonNull(data, "data");
        this.world = Objects.requireNonNull(world, "world");
        restoreInventory(data);
        experience = data.experience();
        health = data.health();
        hunger = data.hunger();
        if (data.y() < world.settings().minY() || data.y() > world.settings().maxY() + 2.0F) {
            moveToWorld(world);
            gameMode = data.gameMode();
            return;
        }
        this.x = data.x();
        this.y = data.y();
        this.z = data.z();
        this.pitch = data.pitch();
        this.yaw = data.yaw();
        this.headYaw = data.headYaw();
        this.onGround = data.onGround();
        this.gameMode = data.gameMode();
    }

    public synchronized void setGameMode(int gameMode) {
        ensureOpen();
        if (gameMode < 0 || gameMode > 6) throw new IllegalArgumentException("Invalid game mode " + gameMode);
        this.gameMode = gameMode;
    }

    public synchronized void setCommandGameMode(int gameMode) {
        setGameMode(gameMode);
        worldGameMode = null;
    }

    synchronized void restoreInventory(PlayerData data) {
        inventory = data.inventory();
        inventoryReceipt = data.inventoryReceipt();
        enderChest = data.enderChest();
        for (var potion : POTIONS) {
            durations[potion.ordinal()] = data.health() == 0 || potion.ticks == 0 ? 0 : data.effects().getOrDefault(potion.name(), 0);
        }
    }

    public synchronized void setWorldGameMode(Integer mode) {
        ensureOpen();
        if (mode != null && mode != 0 && mode != 1) throw new IllegalArgumentException("Invalid world game mode");
        worldGameMode = mode;
    }

    public synchronized void setCreativeInventory(BuildingInventory inventory) {
        setActiveInventory(inventory);
    }

    public synchronized void setSurvivalInventory(BuildingInventory inventory) {
        setActiveInventory(inventory);
    }

    public synchronized void selectHotbarSlot(int slot) {
        ensureOpen();
        inventory = inventory.select(slot);
    }

    public synchronized boolean useHeldItem(int slot, int itemId) {
        ensureOpen();
        int mode = gameMode();
        if (!alive() || slot != inventory.selectedSlot() || mode != 1 && !isSurvivalOrAdventure(mode)) return false;
        var held = inventory.held();
        if (held.count() == 0 || ItemRegistry.MATERIALS.get(held.materialIndex()).itemId() != itemId) return false;
        if (mode != 1) setActiveInventory(inventory.contents().withSlot(slot, held.withCount(held.count() - 1)));
        return true;
    }

    public synchronized boolean wearSelectedTool() {
        return wearSelectedTool(false);
    }

    public synchronized boolean wearSelectedTool(boolean melee) {
        ensureOpen();
        if (!takesSurvivalDamage()) return false;
        int slot = inventory.selectedSlot();
        var held = inventory.held();
        if (held.count() == 0) return false;
        var material = ItemRegistry.MATERIALS.get(held.materialIndex());
        if (!material.tool()) return false;
        boolean sword = material.miningTool().type() == MiningTool.ToolType.SWORD;
        var worn = held.wear(melee == sword ? 1 : 2);
        if (worn == held) return false;
        setActiveInventory(inventory.contents().withSlot(slot, worn));
        return worn.count() == 0;
    }

    public synchronized boolean wearSelectedDurableItem() {
        ensureOpen();
        if (!takesSurvivalDamage()) return false;
        int slot = inventory.selectedSlot();
        var held = inventory.held();
        if (held.count() == 0 || held.metadata().durability(
                ItemRegistry.MATERIALS.get(held.materialIndex()).maxDurability()) == 0) return false;
        var worn = held.wear(1);
        setActiveInventory(inventory.contents().withSlot(slot, worn));
        return worn.count() == 0;
    }

    public synchronized boolean placeFromHotbar(BlockPosition target, int slot, int itemId,
                                                BlockState expected, BlockState replacement) {
        return placeFromHotbar(target, slot, itemId, expected, replacement, null, null);
    }

    public synchronized boolean placeFromHotbar(BlockPosition target, int slot, int itemId,
                                                BlockState expected, BlockState replacement,
                                                BlockState upperExpected, BlockState upperReplacement) {
        ensureOpen();
        int mode = gameMode();
        if ((mode != 0 && mode != 1 && mode != 5) || slot != inventory.selectedSlot()) return false;
        BuildingInventory.Stack stack = inventory.held();
        if (stack.count() == 0) return false;
        BuildingHotbar.Material material = ItemRegistry.MATERIALS.get(stack.materialIndex());
        if (material.itemId() != itemId) return false;
        boolean ordinary = FluidFlow.canReplace(expected)
                && (replacement.identifier().equals(material.identifier()) || BlockAttachments.sign(replacement.identifier())
                && BlockAttachments.signItem(replacement.identifier()).equals(material.identifier()));
        boolean slabMerge = material.identifier().endsWith("_slab")
                && expected.identifier().equals(material.identifier())
                && replacement.identifier().equals(ItemRegistry.doubleSlab(material.identifier()));
        if (!ordinary && !slabMerge) return false;
        int placedState = world.blockStates().stateId(replacement);
        int expectedId = world.blockStates().stateId(expected);
        if (upperReplacement != null) {
            if (!BlockAttachments.door(replacement.identifier())
                    || !upperReplacement.identifier().equals(replacement.identifier())
                    || !upperExpected.identifier().equals("minecraft:air")) return false;
            if (!world.compareAndSetVerticalPair(target, expectedId, world.blockStates().stateId(upperExpected),
                    placedState, world.blockStates().stateId(upperReplacement))) return false;
        } else if (BlockAttachments.door(replacement.identifier())
                || world.compareAndSetBlockStateId(target, expectedId, placedState).isEmpty()) return false;
        if (mode != 1) setActiveInventory(inventory.contents().withSlot(slot, stack.withCount(stack.count() - 1)));
        return true;
    }

    public synchronized boolean plantWheat(BlockPosition soil, int slot) {
        return plantCrop(soil, slot, Crop.WHEAT);
    }

    public synchronized boolean plantCrop(BlockPosition soil, int slot, Crop crop) {
        ensureOpen();
        int mode = gameMode();
        if (!alive() || (mode != 0 && mode != 1 && mode != 5) || slot != inventory.selectedSlot()
                || soil.y() < world.settings().minY() || soil.y() >= world.settings().maxY()) return false;
        var held = inventory.held();
        if (held.count() == 0 || !ItemRegistry.MATERIALS.get(held.materialIndex()).identifier().equals(crop.seed)) {
            return false;
        }
        var ground = world.blockState(soil.x(), soil.y(), soil.z());
        var registry = world.blockStates();
        if (!WheatFarming.canPlantOn(ground)) return false;
        var farmland = ground.identifier().equals(WheatFarming.FARMLAND) ? ground
                : registry.type(WheatFarming.FARMLAND).defaultState();
        int air = registry.stateId(registry.type("minecraft:air").defaultState());
        if (!world.compareAndSetVerticalPair(soil, registry.stateId(ground), air, registry.stateId(farmland),
                registry.stateId(crop.state(registry, 0)))) return false;
        if (mode != 1) setActiveInventory(inventory.contents().withSlot(slot, held.withCount(held.count() - 1)));
        return true;
    }

    public synchronized boolean fertilize(BlockPosition pos, int slot, BlockState expected, BlockState grown) {
        ensureOpen();
        int mode = gameMode();
        var held = inventory.held();
        if (!alive() || (mode != 0 && mode != 1 && mode != 5) || slot != inventory.selectedSlot()
                || held.count() == 0 || held.materialIndex() != ItemRegistry.materialIndex(Crop.BONE_MEAL)
                || Crop.age(expected) < 0 || !expected.identifier().equals(grown.identifier())
                || Crop.age(grown) <= Crop.age(expected) || pos.y() <= world.settings().minY()) return false;
        var soil = BlockAttachments.below(pos);
        var ground = BlockAttachments.state(world, soil);
        if (!ground.identifier().equals(WheatFarming.FARMLAND)) return false;
        var registry = world.blockStates();
        int soilId = registry.stateId(ground);
        if (!world.compareAndSetVerticalPair(soil, soilId, registry.stateId(expected), soilId,
                registry.stateId(grown))) return false;
        if (mode != 1) setActiveInventory(inventory.contents().withSlot(slot, held.withCount(held.count() - 1)));
        return true;
    }

    public synchronized BucketResult useBucket(BlockPosition target, int slot, Bucket bucket) {
        if (!BlockAttachments.inside(world, target)) return null;
        return useBucket(target, slot, bucket, BlockAttachments.state(world, target));
    }

    public synchronized BucketResult useBucket(BlockPosition target, int slot, Bucket bucket, BlockState expected) {
        ensureOpen();
        int mode = gameMode();
        if (!alive() || (mode != 0 && mode != 1 && mode != 5) || slot != inventory.selectedSlot()
                || !BlockAttachments.inside(world, target)) return null;
        var held = inventory.held();
        if (held.count() == 0 || !ItemRegistry.MATERIALS.get(held.materialIndex()).identifier().equals(bucket.item()))
            return null;
        var result = bucket == Bucket.EMPTY ? Bucket.source(expected) : Bucket.EMPTY;
        if (result == null || bucket != Bucket.EMPTY && !bucket.canPourInto(expected)) return null;
        var next = inventory.contents();
        var dropped = BuildingInventory.Stack.EMPTY;
        if (mode != 1) {
            var produced = new BuildingInventory.Stack(ItemRegistry.materialIndex(result.item()), 1);
            if (held.count() == 1) next = next.withSlot(slot, produced);
            else {
                var insertion = next.withSlot(slot, held.withCount(held.count() - 1)).insert(produced);
                next = insertion.inventory();
                dropped = insertion.remainder();
            }
        }
        if (bucket.evaporates(world.settings().dimensionId())) {
            if (!BlockAttachments.state(world, target).equals(expected)) return null;
        } else {
            var registry = world.blockStates();
            var replacement = bucket == Bucket.EMPTY ? "minecraft:air" : bucket.liquid();
            int replacementId = registry.stateId(registry.type(replacement).defaultState());
            if (world.compareAndSetBlockStateId(target, registry.stateId(expected), replacementId).isEmpty()) return null;
        }
        if (mode != 1) setActiveInventory(next);
        return new BucketResult(dropped);
    }

    public record BucketResult(BuildingInventory.Stack dropped) {}

    public synchronized void markInitialized() {
        ensureOpen();
        initialized = true;
    }

    public synchronized void close() {
        closed = true;
        initialized = false;
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Player is closed");
    }

    private static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) throw new IllegalArgumentException(name + " cannot be blank");
        return value;
    }
}
