package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.event.EventBus;
import com.jaiden.steorra.api.event.BlockGrowEvent;
import com.jaiden.steorra.api.event.BlockPhysicsEvent;
import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent;
import com.jaiden.steorra.api.event.SpawnerSpawnEvent;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;

import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.world.generator.OverworldGenerator;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingStackCodec;
import com.jaiden.steorra.api.item.ItemDropTables;
import com.jaiden.steorra.api.item.EnchantmentRegistry;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

public final class BuildingStorage {
    public static final int CHEST_SIZE = 27;
    private static final int LEGACY_MAGIC = 0x53544931;
    private static final int DURABILITY_MAGIC = 0x53544932;
    private static final int WHEAT_MAGIC = 0x53544933;
    private static final int BLOCK_UPDATES_MAGIC = 0x53544934;
    private static final int FURNACE_MAGIC = 0x53544935;
    private static final int TNT_MAGIC = 0x53544936;
    private static final int PRE_METADATA_MAGIC = 0x53544937;
    private static final int PRE_HOPPER_MAGIC = 0x53544938;
    private static final int PRE_SIGN_MAGIC = 0x53544939;
    private static final int PRE_ORB_MAGIC = 0x5354493A;
    private static final int PRE_FURNACE_XP_MAGIC = 0x5354493B;
    private static final int PRE_STACK_MAGIC = 0x5354493C;
    private static final int MAGIC = 0x5354493D;
    private static final long DROP_LIFETIME = TimeUnit.MINUTES.toMillis(5);
    private static final int FALL_DELAY = 2;
    private static final int UNLOADED_RETRY_DELAY = 20;
    private static final int MAX_BLOCK_UPDATES_PER_TICK = 64;
    private static final String AIR = "minecraft:air";
    private static final String SPAWNER = "minecraft:mob_spawner";
    private static final List<BuildingInventory.Stack> EMPTY_CHEST =
            Collections.nCopies(CHEST_SIZE, BuildingInventory.Stack.EMPTY);
    private final World world;
    private final Path file;
    private final Map<BlockPosition, List<BuildingInventory.Stack>> chests = new HashMap<>();
    private final Map<BlockPosition, SignText> signs = new HashMap<>();
    private final Map<BlockPosition, List<BuildingInventory.Stack>> hoppers = new LinkedHashMap<>();
    private boolean transferring;
    private final Map<BlockPosition, FurnaceState> furnaces = new HashMap<>();
    private final Map<Long, Drop> drops = new LinkedHashMap<>();
    private final Map<Long, PrimedTnt> primedTnt = new LinkedHashMap<>();
    private final Map<BlockPosition, SpawnerState> spawners = new LinkedHashMap<>();
    private final ScheduledBlockUpdates updates = new ScheduledBlockUpdates();
    private final FluidFlow fluids;
    private final FireSimulation fire;
    private final ExplosionEngine explosions;
    private EventBus eventBus;
    private ItemDropTables dropTables;
    public void setDropTables(ItemDropTables dropTables) { this.dropTables = dropTables; }
    private ExplosionDamageListener explosionDamage = (world, x, y, z, power) -> {};
    private SpawnerHandler spawnerHandler;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Map<Long, ExperienceOrb> orbs = new LinkedHashMap<>();
    private long nextOrbId = 1L << 44;
    private long nextDropId = 1L << 40;
    private long nextTntId = 1L << 42;
    private boolean dirty;
    private int savedDayTime;

    public BuildingStorage(World world, Path file) {
        this.world = Objects.requireNonNull(world, "world");
        this.file = file;
        this.fluids = new FluidFlow(world, (position, delay) -> schedule(position, ScheduledBlockUpdates.Kind.FLUID, delay));
        this.fire = new FireSimulation(world, (position, delay) -> schedule(position, ScheduledBlockUpdates.Kind.FIRE, delay));
        this.explosions = new ExplosionEngine(world,
                position -> primeTnt(position, 10 + java.util.concurrent.ThreadLocalRandom.current().nextInt(21)),
                this::dropMinedBlock);
        load();
        world.addBlockChangeListener(this::onBlockChange);
    }

    public World world() { return world; }
    public void setEventBus(EventBus eventBus) {
        this.eventBus = eventBus;
        fluids.setEventBus(eventBus);
        fire.setEventBus(eventBus);
        explosions.setEventBus(eventBus);
    }
    public void setExplosionDamageListener(ExplosionDamageListener listener) {
        explosionDamage = Objects.requireNonNull(listener, "listener");
    }
    public void setSpawnerHandler(SpawnerHandler handler) {
        spawnerHandler = Objects.requireNonNull(handler, "handler");
    }
    public void listen(Runnable listener) { listeners.add(listener); }
    public void unlisten(Runnable listener) { listeners.remove(listener); }

    public synchronized List<BuildingInventory.Stack> contents(BlockPosition pos) {
        var saved = chests.get(pos);
        if (saved != null) return saved;
        if (!(world.generator() instanceof OverworldGenerator)) return EMPTY_CHEST;
        var chunk = world.loadedChunk(pos.x() >> 4, pos.z() >> 4).orElse(null);
        if (chunk == null || pos.y() < chunk.minY() || pos.y() > chunk.maxY()
                || !BlockAttachments.CHEST.equals(chunk.blockState(pos.x() & 15, pos.y(), pos.z() & 15, world.blockStates()).identifier()))
            return EMPTY_CHEST;
        return chests.computeIfAbsent(pos, key -> initialChest(world, key));
    }

    static List<BuildingInventory.Stack> initialChest(World world, BlockPosition pos) {
        if (!(world.generator() instanceof OverworldGenerator generator)) return EMPTY_CHEST;
        String kind = generator.structureChest(world.settings(), pos);
        if (kind == null) return EMPTY_CHEST;
        String[] pool = switch (kind) {
            case "VILLAGE" -> new String[]{"bread", "wheat", "apple", "iron_ingot"};
            case "TEMPLE" -> new String[]{"gold_ingot", "bone", "rotten_flesh", "iron_ingot"};
            case "SHIPWRECK" -> new String[]{"iron_ingot", "paper", "coal", "gold_ingot"};
            case "MINESHAFT" -> new String[]{"coal", "iron_ingot", "bread", "rail"};
            case "STRONGHOLD" -> new String[]{"book", "ender_pearl", "iron_ingot", "bread"};
            case "ANCIENT_CITY" -> new String[]{"gold_ingot", "book", "coal", "diamond"};
            default -> throw new IllegalArgumentException("Unknown structure " + kind);
        };
        var random = new SplittableRandom(world.seed() ^ pos.x() * 0x9E3779B97F4A7C15L ^ pos.z() * 0xD1B54A32D192ED03L);
        var slots = new ArrayList<>(EMPTY_CHEST);
        for (String name : pool) {
            int material = ItemRegistry.materialIndex("minecraft:" + name);
            if (material < 0) continue;
            int index;
            do index = random.nextInt(CHEST_SIZE); while (slots.get(index).count() != 0);
            int count = name.equals("diamond") ? 1 : random.nextInt(1, 5);
            slots.set(index, new BuildingInventory.Stack(material, Math.min(count, ItemRegistry.MATERIALS.get(material).maxStackSize())));
        }
        return List.copyOf(slots);
    }

    public synchronized void setContents(BlockPosition pos, List<BuildingInventory.Stack> items) {
        if (items.size() != CHEST_SIZE) throw new IllegalArgumentException("Invalid chest size");
        if (items.equals(contents(pos))) return;
        chests.put(pos, List.copyOf(items));
        changed();
    }

    public synchronized List<BuildingInventory.Stack> pairedContents(ChestPair pair) {
        var combined = new ArrayList<BuildingInventory.Stack>(2 * CHEST_SIZE);
        combined.addAll(contents(pair.first()));
        combined.addAll(contents(pair.second()));
        return List.copyOf(combined);
    }

    public synchronized void setPairedContents(ChestPair pair, List<BuildingInventory.Stack> items) {
        if (items.size() != 2 * CHEST_SIZE) throw new IllegalArgumentException("Invalid double chest size");
        var left = List.copyOf(items.subList(0, CHEST_SIZE));
        var right = List.copyOf(items.subList(CHEST_SIZE, items.size()));
        chests.put(pair.first(), left);
        chests.put(pair.second(), right);
        changed();
    }

    public synchronized List<Drop> drops() { return List.copyOf(drops.values()); }
    public synchronized List<PrimedTnt> primedTnt() { return List.copyOf(primedTnt.values()); }
    public synchronized Map<BlockPosition, SpawnerState> spawners() { return Map.copyOf(spawners); }

    public synchronized SpawnerState spawnerAt(BlockPosition position) {
        return spawners.get(position);
    }

    public synchronized boolean setSpawnerStack(BlockPosition position, MobSpecies species, int count, UUID placer) {
        var state = spawners.get(position);
        if (state == null || species == MobSpecies.ENDER_DRAGON
                || !BlockAttachments.state(world, position).identifier().equals(SPAWNER)) return false;
        spawners.put(position, new SpawnerState(species, state.delayTicks(), count, placer));
        changed();
        return true;
    }

    public synchronized boolean mergeSpawners(BlockPosition source, BlockPosition target, int maximum) {
        if (source.equals(target) || maximum < 1 || maximum > 100) return false;
        var from = spawners.get(source);
        var to = spawners.get(target);
        if (from == null || to == null || from.species() != to.species() || from.count() + to.count() > maximum)
            return false;
        var block = BlockAttachments.state(world, source);
        if (!block.identifier().equals(SPAWNER) || !BlockAttachments.state(world, target).identifier().equals(SPAWNER))
            return false;
        var states = world.blockStates();
        if (world.compareAndSetBlockStateId(source, states.stateId(block),
                states.stateId(states.type(AIR).defaultState())).isEmpty()) return false;
        spawners.put(target, new SpawnerState(to.species(), Math.min(from.delayTicks(), to.delayTicks()),
                from.count() + to.count(), to.placer()));
        changed();
        return true;
    }

    public synchronized boolean configureSpawner(BlockPosition position, MobSpecies species) {
        if (species == MobSpecies.ENDER_DRAGON) return false;
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(species, "species");
        if (!BlockAttachments.inside(world, position)
                || !BlockAttachments.state(world, position).identifier().equals(SPAWNER)) return false;
        var previous = spawners.get(position);
        spawners.put(position, new SpawnerState(species, previous == null ? 20 : previous.delayTicks(),
                previous == null ? 1 : previous.count(), previous == null ? null : previous.placer()));
        changed();
        return true;
    }

    public boolean configureSpawner(BlockPosition position, String entityType) {
        Objects.requireNonNull(entityType, "entityType");
        var species = MobSpecies.byName(entityType);
        return species != null && configureSpawner(position, species);
    }

    public boolean primeTnt(BlockPosition position) { return primeTnt(position, 80); }

    private synchronized boolean primeTnt(BlockPosition position, int fuseTicks) {
        if (!BlockAttachments.inside(world, position)) return false;
        var before = BlockAttachments.state(world, position);
        if (!before.identifier().equals("minecraft:tnt")) return false;
        var air = world.blockStates().type(AIR).defaultState();
        if (world.compareAndSetBlockStateId(position, world.blockStates().stateId(before),
                world.blockStates().stateId(air)).isEmpty()) return false;
        long id = nextTntId++;
        primedTnt.put(id, new PrimedTnt(id, position.x() + 0.5F, position.y(), position.z() + 0.5F, fuseTicks));
        changed();
        return true;
    }

    private void tickPrimedTnt() {
        var due = new ArrayList<PrimedTnt>();
        synchronized (this) {
            for (var entry : primedTnt.entrySet()) {
                var current = entry.getValue();
                if (current.fuseTicks() <= 1) due.add(current);
                else entry.setValue(new PrimedTnt(current.id(), current.x(), current.y(), current.z(),
                        current.fuseTicks() - 1));
            }
            for (var tnt : due) primedTnt.remove(tnt.id());
            if (!primedTnt.isEmpty()) dirty = true;
        }
        if (!due.isEmpty()) changed();
        for (var tnt : due) {
            if (explosions.explode(tnt.id(), tnt.x(), tnt.y(), tnt.z(), 4))
                explosionDamage.apply(world, tnt.x(), tnt.y(), tnt.z(), 4);
        }
    }

    public record SignText(String text) {
        public SignText {
            String[] lines = text.split("\n", -1);
            if (lines.length > 4) throw new IllegalArgumentException("Too many sign lines");
            for (var line : lines) {
                if (line.length() > 32 || line.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException("Invalid sign line");
            }
        }
    }

    public synchronized SignText sign(BlockPosition pos) { return signs.get(pos); }

    public synchronized boolean editSign(BlockPosition pos, SignText expected, SignText updated) {
        if (expected == null || signs.get(pos) != expected) return false;
        signs.put(pos, Objects.requireNonNull(updated));
        dirty = true;
        return true;
    }

    public synchronized Set<BlockPosition> blockEntities() {
        var positions = new java.util.HashSet<>(chests.keySet());
        positions.addAll(signs.keySet());
        return positions;
    }

    public synchronized Set<BlockPosition> chests() { return Set.copyOf(chests.keySet()); }

    public synchronized List<BuildingInventory.Stack> hopper(BlockPosition pos) {
        return hoppers.getOrDefault(pos, HopperTransfers.EMPTY);
    }

    public synchronized void setHopper(BlockPosition pos, List<BuildingInventory.Stack> items) {
        if (items.size() != HopperTransfers.SIZE) throw new IllegalArgumentException("Invalid hopper size");
        if (items.equals(hopper(pos))) return;
        hoppers.put(pos, List.copyOf(items));
        changed();
    }

    public synchronized void tickHoppers(long tick) {
        tickHoppers(tick, System.currentTimeMillis());
    }

    synchronized void tickHoppers(long tick, long now) {
        if (hoppers.isEmpty() || transferring || tick % 8 != 0) return;
        transferring = true;
        try {
            var cycle = new HopperTransfers(world, eventBus, hoppers, chests, furnaces, drops);
            if (cycle.run(now)) changed();
        } finally {
            transferring = false;
        }
    }

    public synchronized FurnaceState furnace(BlockPosition pos) {
        return furnaces.getOrDefault(pos, FurnaceState.EMPTY);
    }

    public synchronized void setFurnace(BlockPosition pos, List<BuildingInventory.Stack> slots) {
        updateFurnace(pos, slots);
    }

    public synchronized int updateFurnace(BlockPosition pos, List<BuildingInventory.Stack> slots) {
        FurnaceState previous = furnace(pos);
        FurnaceState next = previous.withPlayerSlots(slots);
        if (previous.equals(next)) return 0;
        furnaces.put(pos, next);
        changed();
        return previous.experience() - next.experience();
    }

    public synchronized void tickFurnaces() {
        boolean updated = false;
        for (var iterator = furnaces.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            var pos = entry.getKey();
            var furnace = entry.getValue();
            var loaded = world.loadedChunk(pos.x() >> 4, pos.z() >> 4).orElse(null);
            if (loaded == null) continue;
            int state = loaded.blockStateId(pos.x() & 15, pos.y(), pos.z() & 15);
            var block = world.blockStates().state(state);
            if (!FurnaceState.isFurnace(block.identifier())) {
                iterator.remove();
                updated = true;
                continue;
            }
            if (furnace.active()) {
                furnace = furnace.tick();
                entry.setValue(furnace);
                updated = true;
            }
            String desired = furnace.fuelLeft() > 0 ? FurnaceState.LIT_BLOCK : CraftingRecipe.FURNACE_BLOCK;
            if (!block.identifier().equals(desired)) {
                var registry = world.blockStates();
                var replacement = registry.type(desired).state(block.properties());
                world.compareAndSetBlockStateId(pos, state, registry.stateId(replacement));
            }
        }
        if (updated) changed();
    }

    public void dropMinedBlock(BlockChange change) {
        dropMinedBlock(change, BuildingInventory.Stack.EMPTY);
    }

    public void dropMinedBlock(BlockChange change, BuildingInventory.Stack tool) {
        var custom = dropTables == null ? null : dropTables.blockDrops(change);
        if (custom != null) {
            var pos = change.position();
            for (var stack : custom) drop(stack, pos.x() + 0.5F, pos.y() + 0.25F, pos.z() + 0.5F);
            return;
        }
        String identifier = change.oldState().identifier();
        if (identifier.equals(FurnaceState.LIT_BLOCK)) identifier = CraftingRecipe.FURNACE_BLOCK;
        if (BlockAttachments.sign(identifier)) {
            dropMaterial(change.position(), BlockAttachments.signItem(identifier), 1);
            return;
        }
        int age = Crop.age(change.oldState());
        var crop = Crop.fromBlock(change.oldState().identifier());
        if (crop != null && age >= 0) {
            if (age < Crop.MATURE) dropMaterial(change.position(), crop.seed, 1);
            else if (crop.seed.equals(crop.produce)) dropMaterial(change.position(), crop.produce, 3);
            else {
                dropMaterial(change.position(), crop.seed, 2);
                dropMaterial(change.position(), crop.produce, 1);
            }
            return;
        }
        if (identifier.equals("minecraft:reinforced_deepslate")) return;
        if (tool.count() > 0 && EnchantmentRegistry.level(tool, "silk_touch") > 0
                && ItemRegistry.materialIndex(identifier) >= 0) {
            dropMaterial(change.position(), identifier, 1);
            return;
        }
        if (identifier.equals(BlockAttachments.ENDER_CHEST)) {
            dropMaterial(change.position(), "minecraft:obsidian", 8);
            return;
        }
        var random = java.util.concurrent.ThreadLocalRandom.current();
        int fortune = tool.count() == 0 ? 0 : Math.clamp(EnchantmentRegistry.level(tool, "fortune"), 0, 3);
        if (identifier.endsWith("double_cut_copper_slab")) {
            dropMaterial(change.position(), identifier.replace("double_cut_copper_slab", "cut_copper_slab"), 2);
            return;
        }
        if (identifier.endsWith("_double_slab")) {
            dropMaterial(change.position(), identifier.replace("_double_slab", "_slab"), 2);
            return;
        }
        if (identifier.endsWith("_leaves") || identifier.endsWith("_leaves_flowered")) {
            if (tool.count() > 0 && tool.materialIndex() == ItemRegistry.materialIndex("minecraft:shears")) {
                dropMaterial(change.position(), identifier, 1);
            } else {
                if (random.nextInt(50 - fortune * 8) == 0) dropMaterial(change.position(), "minecraft:stick", random.nextInt(1, 3));
                if ((identifier.equals("minecraft:oak_leaves") || identifier.equals("minecraft:dark_oak_leaves"))
                        && random.nextInt(200 - fortune * 25) == 0) dropMaterial(change.position(), "minecraft:apple", 1);
            }
            return;
        }
        int count = switch (identifier) {
            case "minecraft:snow" -> 4;
            case "minecraft:nether_gold_ore" -> random.nextInt(2, 7) * oreMultiplier(fortune);
            case "minecraft:clay" -> 4;
            case "minecraft:bookshelf" -> 3;
            case "minecraft:melon_block" -> Math.min(9, random.nextInt(3, 8) + random.nextInt(fortune + 1));
            case "minecraft:glowstone" -> Math.min(4, random.nextInt(2, 5) + random.nextInt(fortune + 1));
            case "minecraft:sea_lantern" -> Math.min(5, random.nextInt(2, 4) + random.nextInt(fortune + 1));
            case "minecraft:redstone_ore", "minecraft:deepslate_redstone_ore",
                    "minecraft:lit_redstone_ore", "minecraft:lit_deepslate_redstone_ore" ->
                    random.nextInt(4, 6) + random.nextInt(fortune + 1);
            case "minecraft:lapis_ore", "minecraft:deepslate_lapis_ore" -> random.nextInt(4, 10) * oreMultiplier(fortune);
            case "minecraft:copper_ore", "minecraft:deepslate_copper_ore" -> random.nextInt(2, 6) * oreMultiplier(fortune);
            default -> identifier.endsWith("_ore") ? oreMultiplier(fortune) : 1;
        };
        String material = switch (identifier) {
            case SPAWNER -> "";
            case "minecraft:stone" -> "minecraft:cobblestone";
            case "minecraft:snow" -> "minecraft:snowball";
            case "minecraft:nether_gold_ore" -> "minecraft:gold_nugget";
            case "minecraft:quartz_ore" -> "minecraft:quartz";
            case "minecraft:grass_block", "minecraft:podzol", "minecraft:farmland" -> "minecraft:dirt";
            case "minecraft:clay" -> "minecraft:clay_ball";
            case "minecraft:bookshelf" -> "minecraft:book";
            case "minecraft:melon_block" -> "minecraft:melon_slice";
            case "minecraft:glowstone" -> "minecraft:glowstone_dust";
            case "minecraft:sea_lantern" -> "minecraft:prismarine_crystals";
            case "minecraft:gravel" -> random.nextInt(switch (fortune) {
                case 1 -> 7;
                case 2 -> 4;
                case 3 -> 1;
                default -> 10;
            }) == 0 ? "minecraft:flint" : identifier;
            case "minecraft:coal_ore", "minecraft:deepslate_coal_ore" -> "minecraft:coal";
            case "minecraft:iron_ore", "minecraft:deepslate_iron_ore" -> "minecraft:raw_iron";
            case "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore" -> "minecraft:diamond";
            case "minecraft:gold_ore", "minecraft:deepslate_gold_ore" -> "minecraft:raw_gold";
            case "minecraft:copper_ore", "minecraft:deepslate_copper_ore" -> "minecraft:raw_copper";
            case "minecraft:emerald_ore", "minecraft:deepslate_emerald_ore" -> "minecraft:emerald";
            case "minecraft:lapis_ore", "minecraft:deepslate_lapis_ore" -> "minecraft:lapis_lazuli";
            case "minecraft:redstone_ore", "minecraft:deepslate_redstone_ore",
                    "minecraft:lit_redstone_ore", "minecraft:lit_deepslate_redstone_ore" -> "minecraft:redstone";
            case "minecraft:deepslate" -> "minecraft:cobbled_deepslate";
            case "minecraft:short_grass" -> WheatFarming.SEEDS;
            case "minecraft:deadbush" -> "minecraft:stick";
            case "minecraft:glass", "minecraft:ice", "minecraft:packed_ice", "minecraft:blue_ice" -> "";
            default -> identifier.endsWith("_stained_glass") || identifier.endsWith("glass_pane") ? "" : identifier;
        };
        dropMaterial(change.position(), material, count);
    }

    private static int oreMultiplier(int fortune) {
        return fortune == 0 ? 1 : Math.max(1, java.util.concurrent.ThreadLocalRandom.current().nextInt(fortune + 2));
    }

    private void dropMaterial(BlockPosition pos, String material, int count) {
        int index = ItemRegistry.materialIndex(material);
        if (index < 0) return;
        int limit = ItemRegistry.MATERIALS.get(index).maxStackSize();
        for (int left = count; left > 0; left -= limit) {
            drop(new BuildingInventory.Stack(index, Math.min(left, limit)), pos.x() + 0.5F,
                    pos.y() + 0.25F, pos.z() + 0.5F);
        }
    }

    public synchronized void dropAnimalLoot(MobSpecies species, float x, float y, float z) {
        dropAnimalLoot(species, x, y, z, 0);
    }

    public synchronized void dropAnimalLoot(MobSpecies species, float x, float y, float z, int looting) {
        var custom = dropTables == null ? null : dropTables.mobDrops(world, species);
        if (custom != null) {
            for (var stack : custom) drop(stack, x, y, z);
            return;
        }
        if (species == MobSpecies.ENDER_DRAGON) return;
        if (species.hostile()) {
            drop(new BuildingInventory.Stack(ItemRegistry.materialIndex("minecraft:rotten_flesh"),
                    1 + java.util.concurrent.ThreadLocalRandom.current().nextInt(Math.max(0, looting) + 1)), x, y, z);
            return;
        }
        String meat = species == MobSpecies.COW ? "minecraft:beef" : "minecraft:chicken";
        String material = species == MobSpecies.COW ? "minecraft:leather" : "minecraft:feather";
        drop(new BuildingInventory.Stack(ItemRegistry.materialIndex(meat),
                (species == MobSpecies.COW ? 2 : 1)
                        + java.util.concurrent.ThreadLocalRandom.current().nextInt(Math.max(0, looting) + 1)), x, y, z);
        drop(new BuildingInventory.Stack(ItemRegistry.materialIndex(material), 1), x, y, z);
    }

    public synchronized void drop(BuildingInventory.Stack stack, float x, float y, float z) {
        if (stack.count() == 0) return;
        addDrop(stack, x, y, z, System.currentTimeMillis(), 0, 0.2F, 0);
        changed();
    }

    public synchronized void toss(BuildingInventory.Stack stack, SteorraPlayer player) {
        if (stack.count() == 0) return;
        double yaw = Math.toRadians(player.yaw());
        double pitch = Math.toRadians(Math.clamp(player.pitch(), -90F, 90F));
        float speed = 0.3F * (float) Math.cos(pitch);
        float vx = -(float) Math.sin(yaw) * speed;
        float vy = 0.1F - (float) Math.sin(pitch) * 0.3F;
        float vz = (float) Math.cos(yaw) * speed;
        addDrop(stack, player.x(), player.y() - 0.3F, player.z(), System.currentTimeMillis(), vx, vy, vz);
        changed();
    }

    private void addDrop(BuildingInventory.Stack stack, float x, float y, float z, long now,
                         float vx, float vy, float vz) {
        long id = nextDropId++;
        drops.put(id, new Drop(id, stack, x, y, z, now + 650, now + DROP_LIFETIME, vx, vy, vz));
    }

    public synchronized boolean dropDeathLoot(SteorraPlayer player, float feetY) {
        var loot = player.takeDeathLoot(world);
        if (loot == null) return false;
        dropDeathLoot(loot, feetY);
        return true;
    }

    public synchronized void dropDeathLoot(SteorraPlayer.DeathLoot loot, float feetY) {
        long now = System.currentTimeMillis();
        for (var stack : loot.items()) {
            if (EnchantmentRegistry.level(stack, "vanishing") == 0)
                addDrop(stack, loot.x(), feetY + 0.15F, loot.z(), now, 0, 0.2F, 0);
        }
        changed();
    }

    public synchronized boolean available(Drop drop, long now) {
        return drop.pickupAt() <= now && now < drop.expiresAt() && drop.equals(drops.get(drop.id()));
    }

    public synchronized void collect(Drop original, BuildingInventory.Stack remainder) {
        if (!original.equals(drops.get(original.id()))) throw new IllegalStateException("Drop changed during pickup");
        if (remainder.count() == 0) drops.remove(original.id());
        else drops.put(original.id(), original.withStack(remainder));
        changed();
    }

    public synchronized void expireDrops(long now) {
        if (drops.values().removeIf(drop -> drop.expiresAt() <= now)) changed();
    }

    public synchronized void maintainDrops(long now) {
        expireDrops(now);
        if (drops.size() > 1 && mergeDrops(now)) changed();
    }

    private record MergeCell(int x, int y, int z, BuildingInventory.Stack kind) {
        static MergeCell of(Drop drop, BuildingInventory.Stack kind) {
            return new MergeCell((int) Math.floor(drop.x()), (int) Math.floor(drop.y()), (int) Math.floor(drop.z()), kind);
        }
    }

    private boolean mergeDrops(long now) {
        var partial = new HashMap<MergeCell, List<Drop>>();
        boolean updated = false;
        for (var it = drops.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            Drop source = entry.getValue();
            var stack = source.stack();
            if (source.pickupAt() > now || source.moving() || stack.count() == stack.maxStackSize()) continue;
            var kind = stack.withCount(1);
            int remaining = stack.count();
            Drop target;
            while (remaining > 0 && (target = takeNearby(partial, source, kind)) != null) {
                int moved = Math.min(remaining, stack.maxStackSize() - target.stack().count());
                var combined = stack.withCount(target.stack().count() + moved);
                Drop merged = new Drop(target.id(), combined, target.x(), target.y(), target.z(),
                        Math.max(source.pickupAt(), target.pickupAt()), Math.max(source.expiresAt(), target.expiresAt()));
                drops.put(target.id(), merged);
                if (combined.count() < combined.maxStackSize()) partial.get(MergeCell.of(target, kind)).add(merged);
                remaining -= moved;
                updated = true;
            }
            if (remaining == 0) {
                it.remove();
                continue;
            }
            if (remaining != stack.count()) {
                source = new Drop(source.id(), stack.withCount(remaining), source.x(), source.y(), source.z(),
                        source.pickupAt(), source.expiresAt());
                entry.setValue(source);
            }
            partial.computeIfAbsent(MergeCell.of(source, kind), ignored -> new ArrayList<>(1)).add(source);
        }
        return updated;
    }

    private static Drop takeNearby(Map<MergeCell, List<Drop>> partial, Drop source, BuildingInventory.Stack kind) {
        for (int x = (int) Math.floor(source.x() - 0.5); x <= Math.floor(source.x() + 0.5); x++) {
            for (int y = (int) Math.floor(source.y() - 0.5); y <= Math.floor(source.y() + 0.5); y++) {
                for (int z = (int) Math.floor(source.z() - 0.5); z <= Math.floor(source.z() + 0.5); z++) {
                    var nearby = partial.get(new MergeCell(x, y, z, kind));
                    if (nearby == null) continue;
                    for (int i = 0; i < nearby.size(); i++) {
                        Drop other = nearby.get(i);
                        float dx = source.x() - other.x(), dy = source.y() - other.y(), dz = source.z() - other.z();
                        if (dx * dx + dy * dy + dz * dz <= 0.25F) return nearby.remove(i);
                    }
                }
            }
        }
        return null;
    }

    public synchronized boolean hasExperience() { return !orbs.isEmpty(); }
    public synchronized List<ExperienceOrb> experienceOrbs() { return List.copyOf(orbs.values()); }

    public synchronized void dropExperience(int points, float x, float y, float z) {
        if (points <= 0) return;
        long id = nextOrbId++;
        orbs.put(id, new ExperienceOrb(id, points, x, y, z, 0.12F, 0));
        changed();
    }

    public synchronized Set<SteorraPlayer> tickExperience(List<SteorraPlayer> players) {
        if (orbs.isEmpty()) return Set.of();
        var collected = new HashSet<SteorraPlayer>();
        boolean refresh = false;
        for (var iterator = orbs.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            var orb = entry.getValue();
            if (!orb.loaded(world)) continue;
            var target = orb.nearest(world, players);
            if (target != null) {
                synchronized (target) {
                    if (orb.collectible(world, target) && target.awardExperience(orb.points())) {
                        iterator.remove();
                        collected.add(target);
                        dirty = refresh = true;
                        continue;
                    }
                }
            }
            var next = orb.advance(world, target);
            if (next == null) iterator.remove();
            else entry.setValue(next);
            dirty = true;
            refresh |= next == null || next.x() != orb.x() || next.y() != orb.y() || next.z() != orb.z();
        }
        if (refresh) changed();
        return collected;
    }

    public void dropMobExperience(MobManager.Mob mob) {
        if (mob.world() == world && mob.health() == 0 && !mob.baby())
            dropExperience(mob.species() == MobSpecies.ENDER_DRAGON ? 500 : mob.species().hostile() ? 5 : 3, mob.x(), mob.feetY() + 0.4F, mob.z());
    }

    private synchronized void tickDrops() {
        boolean moved = false;
        for (var it = drops.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            Drop drop = entry.getValue();
            float x = drop.x(), y = drop.y(), z = drop.z();
            float vx = drop.velocityX(), vz = drop.velocityZ();
            float vy = Math.max(-2F, drop.velocityY() - 0.04F);
            if (vx != 0 || vz != 0) {
                if (world.rules().contains((int) Math.floor(x + vx), (int) Math.floor(z + vz))
                        && PlayerCollision.clearDropPath(world, x, y, z, x + vx, y, z + vz)) {
                    x += vx;
                    z += vz;
                } else {
                    vx = 0;
                    vz = 0;
                }
            }
            float target = y + vy;
            if (vy > 0) {
                if (PlayerCollision.clearDropPath(world, x, y, z, x, target, z)) y = target;
                else vy = 0;
            } else {
                y = PlayerCollision.dropFloor(world, x, y, z, target);
                if (y > target) vx = vy = vz = 0;
            }
            if (y < world.settings().minY() - 64) {
                it.remove();
                moved = true;
                continue;
            }
            if (!drop.moving() && y == drop.y() && vy == 0) continue;
            entry.setValue(new Drop(drop.id(), drop.stack(), x, y, z,
                    drop.pickupAt(), drop.expiresAt(), vx * 0.98F, vy * 0.98F, vz * 0.98F));
            moved = true;
        }
        if (moved) changed();
    }

    public void tickBlocks() {
        tickDrops();
        tickPrimedTnt();
        tickSpawners();
        synchronized (this) {
            updates.advance();
        }
        for (int count = 0; count < MAX_BLOCK_UPDATES_PER_TICK; count++) {
            ScheduledBlockUpdates.Update update;
            synchronized (this) {
                update = updates.pollReady();
                if (update == null) return;
                dirty = true;
            }
            BlockPosition pos = update.position();
            if (world.loadedChunk(Math.floorDiv(pos.x(), 16), Math.floorDiv(pos.z(), 16)).isEmpty()) {
                synchronized (this) {
                    updates.defer(update, UNLOADED_RETRY_DELAY);
                }
            } else {
                switch (update.kind()) {
                    case WHEAT -> growCrop(pos, Crop.MATURE);
                    case CROP -> growCrop(pos, 1);
                    case THAW -> {
                        var ice = BlockAttachments.state(world, pos);
                        if (ice.identifier().equals("minecraft:frosted_ice")) {
                            var registry = world.blockStates();
                            int water = registry.stateId(registry.type("minecraft:water").defaultState());
                            world.compareAndSetBlockStateId(pos, registry.stateId(ice), water);
                        }
                    }
                    case FALL -> fall(pos);
                    case FLUID -> fluids.tick(pos);
                    case FIRE -> { if (world.rules().fireTick()) fire.tick(pos); }
                }
            }
        }
    }

    private synchronized void tickSpawners() {
        if (spawnerHandler == null || spawners.isEmpty()) return;
        var random = java.util.concurrent.ThreadLocalRandom.current();
        for (var pos : List.copyOf(spawners.keySet())) {
            var state = spawners.get(pos);
            if (state == null || world.loadedChunk(Math.floorDiv(pos.x(), 16), Math.floorDiv(pos.z(), 16)).isEmpty())
                continue;
            if (!BlockAttachments.state(world, pos).identifier().equals(SPAWNER)) {
                spawners.remove(pos);
                dirty = true;
                continue;
            }
            if (!spawnerHandler.active(world, pos)) continue;
            if (state.delayTicks() > 1) {
                spawners.replace(pos, state, new SpawnerState(state.species(), state.delayTicks() - 1, state.count(), state.placer()));
                dirty = true;
                continue;
            }
            if (spawnerHandler.nearby(world, pos, state.species()) < 6) {
                for (int attempt = 0; attempt < 4; attempt++) {
                    float x = pos.x() + 0.5F + (random.nextFloat() - random.nextFloat()) * 4;
                    float y = pos.y() + random.nextInt(-1, 2);
                    float z = pos.z() + 0.5F + (random.nextFloat() - random.nextFloat()) * 4;
                    if (!spawnerHandler.canSpawn(world, pos, state.species(), x, y, z)) continue;
                    var event = new SpawnerSpawnEvent(world, pos, state.species().identifier(), x, y, z);
                    if (eventBus != null) eventBus.call(event);
                    if (!event.isCancelled()) spawnerHandler.spawn(world, pos, state.species(), x, y, z);
                }
            }
            int delay = Math.max(10, (200 + random.nextInt(601)) / state.count());
            spawners.replace(pos, state, new SpawnerState(state.species(), delay, state.count(), state.placer()));
            dirty = true;
        }
    }

    private synchronized void schedule(BlockPosition pos, ScheduledBlockUpdates.Kind kind, long delay) {
        if (!BlockAttachments.inside(world, pos)
                || kind != ScheduledBlockUpdates.Kind.FLUID && pos.y() == world.settings().minY()) return;
        updates.schedule(pos, kind, delay);
        dirty = true;
    }

    public void frostWalk(SteorraPlayer actor, int level) {
        if (level <= 0 || !actor.onGround() || actor.world() != world || !actor.alive()) return;
        int cx = (int) Math.floor(actor.x()), cz = (int) Math.floor(actor.z());
        int y = (int) Math.floor(actor.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.01) - 1;
        if (y <= world.settings().minY() || y >= world.settings().maxY()) return;
        var registry = world.blockStates();
        var ice = registry.type("minecraft:frosted_ice").defaultState();
        int radius = 2 + Math.min(level, 2);
        for (int x = cx - radius; x <= cx + radius; x++) for (int z = cz - radius; z <= cz + radius; z++) {
            int dx = x - cx, dz = z - cz;
            if (dx * dx + dz * dz > radius * radius || !world.rules().contains(x, z)
                    || world.loadedChunk(x >> 4, z >> 4).isEmpty()) continue;
            var water = world.blockState(x, y, z);
            if (!water.identifier().equals("minecraft:water")
                    || water.properties().get("liquid_depth") instanceof Number depth && depth.intValue() != 0
                    || !world.blockState(x, y + 1, z).identifier().equals(AIR)) continue;
            var pos = new BlockPosition(x, y, z);
            if (eventBus != null) {
                var edit = new PlayerBlockPlaceEvent.Edit(pos, water, ice);
                var event = new PlayerBlockPlaceEvent(actor, world, List.of(edit),
                        PlayerBlockPlaceEvent.Cause.ITEM);
                eventBus.call(event);
                if (actor.world() != world || !actor.alive()) return;
                if (event.isCancelled()) continue;
            }
            world.compareAndSetBlockStateId(pos, registry.stateId(water), registry.stateId(ice));
        }
    }

    private void growCrop(BlockPosition pos, int stages) {
        var registry = world.blockStates();
        var crop = BlockAttachments.state(world, pos);
        int age = Crop.age(crop);
        var type = Crop.fromBlock(crop.identifier());
        if (type == null || age < 0 || age >= Crop.MATURE) return;
        var soil = BlockAttachments.below(pos);
        var ground = BlockAttachments.state(world, soil);
        var grown = ground.identifier().equals(WheatFarming.FARMLAND)
                ? type.state(registry, Math.min(age + stages, Crop.MATURE))
                : registry.type(AIR).defaultState();
        if (eventBus != null) {
            var event = new BlockGrowEvent(world, pos, crop, grown);
            eventBus.call(event);
            if (event.isCancelled()) {
                if (BlockAttachments.state(world, pos).equals(crop)) refreshBlockUpdate(pos);
                return;
            }
        }
        int soilId = registry.stateId(ground);
        world.compareAndSetVerticalPair(soil, soilId, registry.stateId(crop), soilId, registry.stateId(grown));
    }

    private void fall(BlockPosition pos) {
        var block = BlockAttachments.state(world, pos);
        if (!falls(block.identifier())) return;
        var below = BlockAttachments.below(pos);
        var support = BlockAttachments.state(world, below);
        if (!support.identifier().equals(AIR)) return;
        if (eventBus != null) {
            var event = new BlockPhysicsEvent(world, pos, below, block);
            eventBus.call(event);
            if (event.isCancelled()) return;
        }
        int air = world.blockStates().stateId(support);
        int falling = world.blockStates().stateId(block);
        world.compareAndSetVerticalPair(below, air, falling, falling, air);
    }

    private static boolean falls(String identifier) {
        if (identifier.endsWith("_concrete_powder")) return true;
        return switch (identifier) {
            case "minecraft:sand", "minecraft:red_sand", "minecraft:gravel" -> true;
            default -> false;
        };
    }

    private void onBlockChange(BlockChange change) {
        BlockConnections.changed(change);
        BlockAttachments.supportChanged(change);
        String oldId = change.oldState().identifier();
        String newId = change.newState().identifier();
        if (Crop.age(change.oldState()) >= 0 || Crop.age(change.newState()) >= 0
                || falls(oldId) || falls(newId)) {
            refreshBlockUpdate(change.position());
        }
        if (newId.equals(AIR)) {
            var above = BlockAttachments.above(change.position());
            if (BlockAttachments.inside(world, above) && falls(BlockAttachments.state(world, above).identifier())) {
                schedule(above, ScheduledBlockUpdates.Kind.FALL, FALL_DELAY);
            }
        }
        fluids.changed(change);
        if (newId.equals("minecraft:frosted_ice"))
            schedule(change.position(), ScheduledBlockUpdates.Kind.THAW, java.util.concurrent.ThreadLocalRandom.current().nextInt(60, 121));
        fire.changed(change);
        if (!oldId.equals(SPAWNER) && newId.equals(SPAWNER)) {
            synchronized (this) {
                spawners.putIfAbsent(change.position(), new SpawnerState(MobSpecies.ZOMBIE, 20));
                changed();
            }
        } else if (oldId.equals(SPAWNER) && !newId.equals(SPAWNER)) {
            synchronized (this) {
                if (spawners.remove(change.position()) != null) changed();
            }
        }
        if (newId.equals("minecraft:fire") || newId.equals("minecraft:tnt")) igniteAdjacentTnt(change.position(), newId);
        if (FurnaceState.isFurnace(oldId) != FurnaceState.isFurnace(newId)) {
            synchronized (this) {
                var pos = change.position();
                var removed = furnaces.remove(pos);
                if (removed != null) {
                    changed();
                    if (FurnaceState.isFurnace(oldId)) {
                        dropExperience(removed.experience(), pos.x() + 0.5F, pos.y() + 0.5F, pos.z() + 0.5F);
                        for (var stack : removed.slots()) drop(stack, pos.x() + 0.5F, pos.y() + 0.25F, pos.z() + 0.5F);
                    }
                }
            }
        }
        if (change.oldState().identifier().equals(WheatFarming.FARMLAND)
                && !change.newState().identifier().equals(WheatFarming.FARMLAND)) {
            var above = BlockAttachments.above(change.position());
            if (BlockAttachments.inside(world, above)) {
                var crop = BlockAttachments.state(world, above);
                if (Crop.age(crop) >= 0) {
                    int air = world.blockStates().stateId(world.blockStates().type("minecraft:air").defaultState());
                    world.compareAndSetBlockStateId(above, world.blockStates().stateId(crop), air).ifPresent(this::dropMinedBlock);
                }
            }
        }
        if (!oldId.equals(newId) && (BlockAttachments.sign(oldId) || BlockAttachments.sign(newId))) {
            synchronized (this) {
                if (BlockAttachments.sign(newId)) signs.put(change.position(), new SignText(""));
                else signs.remove(change.position());
                dirty = true;
            }
        }
        if (oldId.equals(HopperTransfers.BLOCK) != newId.equals(HopperTransfers.BLOCK)) {
            synchronized (this) {
                var pos = change.position();
                if (newId.equals(HopperTransfers.BLOCK)) {
                    hoppers.put(pos, HopperTransfers.EMPTY);
                } else {
                    var removed = hoppers.remove(pos);
                    if (removed != null) for (var stack : removed)
                        drop(stack, pos.x() + 0.5F, pos.y() + 0.25F, pos.z() + 0.5F);
                }
                changed();
            }
        }
        if (change.newState().identifier().equals(BlockAttachments.CHEST)) {
            synchronized (this) {
                if (!change.oldState().identifier().equals(BlockAttachments.CHEST)
                        && chests.putIfAbsent(change.position(), EMPTY_CHEST) == null) changed();
            }
        } else if (change.oldState().identifier().equals(BlockAttachments.CHEST)
                && !change.newState().identifier().equals(BlockAttachments.CHEST)) {
            synchronized (this) {
                var pos = change.position();
                var removed = chests.remove(pos);
                if (removed == null) removed = initialChest(world, pos);
                changed();
                for (var stack : removed) {
                    if (stack.count() > 0) drop(stack, pos.x() + 0.5F, pos.y() + 0.25F, pos.z() + 0.5F);
                }
            }
        }
    }

    private void igniteAdjacentTnt(BlockPosition position, String changedId) {
        int[][] directions = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] direction : directions) {
            var neighbor = new BlockPosition(position.x() + direction[0], position.y() + direction[1],
                    position.z() + direction[2]);
            if (!BlockAttachments.inside(world, neighbor)
                    || world.loadedChunk(Math.floorDiv(neighbor.x(), 16), Math.floorDiv(neighbor.z(), 16)).isEmpty()) continue;
            String id = BlockAttachments.state(world, neighbor).identifier();
            if (changedId.equals("minecraft:fire") && id.equals("minecraft:tnt")) primeTnt(neighbor);
            else if (changedId.equals("minecraft:tnt") && id.equals("minecraft:fire")) primeTnt(position);
        }
    }

    private synchronized void refreshBlockUpdate(BlockPosition pos) {
        var current = BlockAttachments.state(world, pos);
        int age = Crop.age(current);
        if (age >= 0 && age < Crop.MATURE) {
            schedule(pos, ScheduledBlockUpdates.Kind.CROP, Crop.delay(age));
        } else if (falls(current.identifier())) {
            schedule(pos, ScheduledBlockUpdates.Kind.FALL, FALL_DELAY);
        } else {
            updates.cancel(pos);
            dirty = true;
        }
    }

    private void changed() {
        dirty = true;
        listeners.forEach(Runnable::run);
    }

    private java.util.concurrent.CompletableFuture<Void> pendingSave;

    public synchronized boolean savePending() {
        return pendingSave != null && !pendingSave.isDone();
    }

    private void awaitSave() {
        if (pendingSave == null) return;
        try {
            pendingSave.join();
        } catch (java.util.concurrent.CompletionException failure) {
            dirty = true;
            System.err.println("[Storage] Retrying failed save for " + world.name() + ": " + failure.getCause());
        } finally {
            pendingSave = null;
        }
    }

    public synchronized void autosave(java.util.concurrent.Executor writer) {
        if (savePending()) return;
        awaitSave();
        int time = world.dayTime();
        if (!needsSave(time)) return;
        var snapshot = encode(time);
        try {
            pendingSave = java.util.concurrent.CompletableFuture.runAsync(() -> writeSnapshot(snapshot), writer);
            savedDayTime = time;
            dirty = false;
        } catch (java.util.concurrent.RejectedExecutionException full) {
            dirty = true;
        }
    }

    public synchronized void save() {
        awaitSave();
        int time = world.dayTime();
        if (!needsSave(time)) return;
        writeSnapshot(encode(time));
        dirty = false;
        savedDayTime = time;
    }

    private boolean needsSave(int dayTime) {
        return file != null && (dirty || savedDayTime != dayTime || updates.size() > 0);
    }

    private ByteArrayOutputStream encode(int dayTime) {
        var snapshot = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(snapshot)) {
            boolean stacked = spawners.values().stream().anyMatch(s -> s.count() > 1 || s.placer() != null);
            output.writeInt(stacked ? MAGIC : PRE_STACK_MAGIC);
            output.writeInt(chests.size());
            for (var chest : chests.entrySet()) {
                output.writeInt(chest.getKey().x());
                output.writeInt(chest.getKey().y());
                output.writeInt(chest.getKey().z());
                for (var stack : chest.getValue()) BuildingStackCodec.write(output, stack);
            }
            output.writeInt(drops.size());
            for (var drop : drops.values()) {
                BuildingStackCodec.write(output, drop.stack());
                output.writeFloat(drop.x());
                output.writeFloat(drop.y());
                output.writeFloat(drop.z());
                output.writeLong(drop.expiresAt());
            }
            output.writeInt(dayTime);
            output.writeInt(updates.size());
            for (var update : updates.pending()) {
                output.writeInt(update.position().x());
                output.writeInt(update.position().y());
                output.writeInt(update.position().z());
                output.writeByte(update.kind().ordinal());
                output.writeLong(updates.remaining(update));
            }
            output.writeInt(furnaces.size());
            for (var entry : furnaces.entrySet()) {
                var pos = entry.getKey();
                var furnace = entry.getValue();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                for (var stack : furnace.slots()) BuildingStackCodec.write(output, stack);
                output.writeInt(furnace.progress());
                output.writeInt(furnace.fuelLeft());
                output.writeInt(furnace.fuelDuration());
                output.writeInt(furnace.experience());
            }
            output.writeInt(primedTnt.size());
            for (var tnt : primedTnt.values()) {
                output.writeFloat(tnt.x());
                output.writeFloat(tnt.y());
                output.writeFloat(tnt.z());
                output.writeInt(tnt.fuseTicks());
            }
            output.writeInt(spawners.size());
            for (var entry : spawners.entrySet()) {
                var pos = entry.getKey();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                output.writeUTF(entry.getValue().species().identifier());
                output.writeInt(entry.getValue().delayTicks());
                if (stacked) {
                    output.writeByte(entry.getValue().count());
                    UUID placer = entry.getValue().placer();
                    output.writeBoolean(placer != null);
                    if (placer != null) {
                        output.writeLong(placer.getMostSignificantBits());
                        output.writeLong(placer.getLeastSignificantBits());
                    }
                }
            }
            output.writeInt(hoppers.size());
            for (var entry : hoppers.entrySet()) {
                var pos = entry.getKey();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                for (var stack : entry.getValue()) BuildingStackCodec.write(output, stack);
            }
            output.writeInt(signs.size());
            for (var entry : signs.entrySet()) {
                var pos = entry.getKey();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                output.writeUTF(entry.getValue().text());
            }
            output.writeInt(orbs.size());
            for (var orb : orbs.values()) {
                output.writeInt(orb.points());
                output.writeFloat(orb.x());
                output.writeFloat(orb.y());
                output.writeFloat(orb.z());
                output.writeFloat(orb.velocityY());
                output.writeInt(orb.age());
            }
        }
        catch (IOException exception) {
            throw new UncheckedIOException("Cannot encode building storage for " + world.name(), exception);
        }
        return snapshot;
    }

    private void writeSnapshot(ByteArrayOutputStream snapshot) {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        String section = "World " + world.name() + " storage write";
        com.jaiden.steorra.core.TimingsProfiler.startSection(section);
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (var stream = Files.newOutputStream(temporary)) {
                snapshot.writeTo(stream);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not save building storage for " + world.name(), exception);
        } finally {
            com.jaiden.steorra.core.TimingsProfiler.endSection(section);
        }
    }

    private void load() {
        if (file == null || !Files.isRegularFile(file)) return;
        try (var input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            int magic = input.readInt();
            if (magic != MAGIC && magic != PRE_STACK_MAGIC && magic != PRE_FURNACE_XP_MAGIC && magic != PRE_ORB_MAGIC && magic != PRE_SIGN_MAGIC && magic != PRE_HOPPER_MAGIC && magic != PRE_METADATA_MAGIC && magic != TNT_MAGIC && magic != FURNACE_MAGIC
                    && magic != BLOCK_UPDATES_MAGIC && magic != WHEAT_MAGIC
                    && magic != DURABILITY_MAGIC && magic != LEGACY_MAGIC) {
                throw new IOException("Invalid building storage file");
            }
            boolean hasDamage = magic != LEGACY_MAGIC;
            boolean hasFurnaceXp = magic == MAGIC || magic == PRE_STACK_MAGIC;
            boolean hasOrbs = hasFurnaceXp || magic == PRE_FURNACE_XP_MAGIC;
            boolean hasSigns = hasOrbs || magic == PRE_ORB_MAGIC;
            boolean hasHoppers = hasSigns || magic == PRE_SIGN_MAGIC;
            boolean hasMetadata = hasHoppers || magic == PRE_HOPPER_MAGIC;
            int chestCount = readCount(input);
            for (int i = 0; i < chestCount; i++) {
                var pos = new BlockPosition(input.readInt(), input.readInt(), input.readInt());
                var slots = new ArrayList<BuildingInventory.Stack>(CHEST_SIZE);
                for (int slot = 0; slot < CHEST_SIZE; slot++)
                    slots.add(BuildingStackCodec.read(input, hasDamage, hasMetadata));
                if (BlockAttachments.inside(world, pos)
                        && BlockAttachments.state(world, pos).identifier().equals(BlockAttachments.CHEST)) {
                    chests.put(pos, List.copyOf(slots));
                }
            }
            int dropCount = readCount(input);
            for (int i = 0; i < dropCount; i++) {
                var stack = BuildingStackCodec.read(input, hasDamage, hasMetadata);
                float x = input.readFloat();
                float y = input.readFloat();
                float z = input.readFloat();
                long expiration = input.readLong();
                if (expiration > System.currentTimeMillis()) {
                    long id = nextDropId++;
                    drops.put(id, new Drop(id, stack, x, y, z, 0, expiration));
                }
            }
            boolean hasBlockUpdates = hasMetadata || magic == PRE_METADATA_MAGIC || magic == TNT_MAGIC || magic == FURNACE_MAGIC
                    || magic == BLOCK_UPDATES_MAGIC;
            if (hasBlockUpdates) {
                world.setDayTime(input.readInt());
                savedDayTime = world.dayTime();
            }
            if (hasBlockUpdates || magic == WHEAT_MAGIC) {
                long now = System.currentTimeMillis();
                var kinds = ScheduledBlockUpdates.Kind.values();
                int updateCount = readCount(input);
                for (int i = 0; i < updateCount; i++) {
                    var pos = new BlockPosition(input.readInt(), input.readInt(), input.readInt());
                    int kind = hasBlockUpdates ? input.readUnsignedByte() : ScheduledBlockUpdates.Kind.WHEAT.ordinal();
                    long ready = input.readLong();
                    if (kind >= kinds.length) throw new IOException("Invalid block update type");
                    long legacyWait = Math.clamp(ready, now, now + 50L * Crop.GROWTH_TICKS) - now;
                    long delay = hasBlockUpdates ? ready : (legacyWait + 49) / 50;
                    schedule(pos, kinds[kind], Math.clamp(delay, 0, Crop.GROWTH_TICKS));
                }
            }
            if (hasMetadata || magic == PRE_METADATA_MAGIC || magic == TNT_MAGIC || magic == FURNACE_MAGIC) {
                int count = readCount(input);
                for (int i = 0; i < count; i++) {
                    var pos = new BlockPosition(input.readInt(), input.readInt(), input.readInt());
                    var slots = List.of(BuildingStackCodec.read(input, true, hasMetadata),
                            BuildingStackCodec.read(input, true, hasMetadata),
                            BuildingStackCodec.read(input, true, hasMetadata));
                    var furnace = new FurnaceState(slots, input.readInt(), input.readInt(), input.readInt(),
                            hasFurnaceXp ? input.readInt() : slots.get(FurnaceState.OUTPUT).count());
                    if (BlockAttachments.inside(world, pos)) furnaces.put(pos, furnace);
                }
            }
            if (hasMetadata || magic == PRE_METADATA_MAGIC || magic == TNT_MAGIC) {
                int count = readCount(input);
                for (int i = 0; i < count; i++) {
                    float x = input.readFloat(), y = input.readFloat(), z = input.readFloat();
                    int fuse = input.readInt();
                    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z) || fuse < 1 || fuse > 80)
                        throw new IOException("Invalid primed TNT");
                    var position = new BlockPosition((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
                    if (BlockAttachments.inside(world, position)) {
                        long id = nextTntId++;
                        primedTnt.put(id, new PrimedTnt(id, x, y, z, fuse));
                    }
                }
            }
            if (hasMetadata || magic == PRE_METADATA_MAGIC) {
                int count = readCount(input);
                for (int i = 0; i < count; i++) {
                    var pos = new BlockPosition(input.readInt(), input.readInt(), input.readInt());
                    String name = input.readUTF();
                    int delay = input.readInt();
                    int size = magic == MAGIC ? input.readUnsignedByte() : 1;
                    UUID placer = magic == MAGIC && input.readBoolean()
                            ? new UUID(input.readLong(), input.readLong()) : null;
                    if (size < 1 || size > 100) throw new IOException("Invalid spawner count");
                    var species = MobSpecies.byName(name);
                    if (species == null || delay < 1 || delay > 800) throw new IOException("Invalid spawner state");
                    if (BlockAttachments.inside(world, pos)
                            && BlockAttachments.state(world, pos).identifier().equals(SPAWNER))
                        spawners.put(pos, new SpawnerState(species, delay, size, placer));
                }
            }
            if (hasHoppers) {
                int count = readCount(input);
                for (int i = 0; i < count; i++) {
                    var pos = new BlockPosition(input.readInt(), input.readInt(), input.readInt());
                    var slots = new ArrayList<BuildingInventory.Stack>(HopperTransfers.SIZE);
                    for (int slot = 0; slot < HopperTransfers.SIZE; slot++)
                        slots.add(BuildingStackCodec.read(input, true, true));
                    if (BlockAttachments.inside(world, pos)) hoppers.put(pos, List.copyOf(slots));
                }
            }
            if (hasSigns) {
                int count = readCount(input);
                for (int i = 0; i < count; i++) {
                    var pos = new BlockPosition(input.readInt(), input.readInt(), input.readInt());
                    var text = new SignText(input.readUTF());
                    if (BlockAttachments.inside(world, pos)) signs.put(pos, text);
                }
            }
            if (hasOrbs) {
                int count = readCount(input);
                for (int i = 0; i < count; i++) {
                    long id = nextOrbId++;
                    orbs.put(id, new ExperienceOrb(id, input.readInt(), input.readFloat(), input.readFloat(),
                            input.readFloat(), input.readFloat(), input.readInt()));
                }
            }
            if (input.read() != -1) throw new IOException("Trailing building storage data");
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not load building storage for " + world.name(), exception);
        }
    }

    private static int readCount(DataInputStream input) throws IOException {
        int value = input.readInt();
        if (value < 0) throw new IOException("Invalid storage record count");
        return value;
    }

    public record Drop(long id, BuildingInventory.Stack stack, float x, float y, float z,
                       long pickupAt, long expiresAt, float velocityX, float velocityY, float velocityZ) {
        public Drop(long id, BuildingInventory.Stack stack, float x, float y, float z,
                    long pickupAt, long expiresAt, float velocityY) {
            this(id, stack, x, y, z, pickupAt, expiresAt, 0, velocityY, 0);
        }

        public boolean moving() {
            return velocityX != 0 || velocityY != 0 || velocityZ != 0;
        }

        Drop withStack(BuildingInventory.Stack replacement) {
            return new Drop(id, replacement, x, y, z, pickupAt, expiresAt, velocityX, velocityY, velocityZ);
        }

        public Drop(long id, BuildingInventory.Stack stack, float x, float y, float z, long pickupAt, long expiresAt) {
            this(id, stack, x, y, z, pickupAt, expiresAt, 0);
        }
    }
    public record PrimedTnt(long id, float x, float y, float z, int fuseTicks) {}
    public record SpawnerState(MobSpecies species, int delayTicks, int count, UUID placer) {
        public SpawnerState(MobSpecies species, int delayTicks) { this(species, delayTicks, 1, null); }

        public SpawnerState {
            Objects.requireNonNull(species);
            if (count < 1 || count > 100) throw new IllegalArgumentException("Invalid spawner count");
        }
    }
    @FunctionalInterface public interface ExplosionDamageListener {
        void apply(World world, float x, float y, float z, float power);
    }
    public interface SpawnerHandler {
        boolean active(World world, BlockPosition position);
        int nearby(World world, BlockPosition position, MobSpecies species);
        boolean canSpawn(World world, BlockPosition position, MobSpecies species, float x, float y, float z);
        boolean spawn(World world, BlockPosition position, MobSpecies species, float x, float y, float z);
    }
}
