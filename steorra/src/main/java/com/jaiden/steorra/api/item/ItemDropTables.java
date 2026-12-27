package com.jaiden.steorra.api.item;

import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.MobSpecies;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class ItemDropTables {
    private final ConcurrentMap<String, BlockDrops> blocks = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, MobDrops> mobs = new ConcurrentHashMap<>();
    public AutoCloseable block(String identifier, BlockDrops drops) {
        Objects.requireNonNull(identifier, "identifier");
        Objects.requireNonNull(drops, "drops");
        if (blocks.putIfAbsent(identifier, drops) != null)
            throw new IllegalArgumentException("Drop table already registered: " + identifier);
        return () -> blocks.remove(identifier, drops);
    }
    public AutoCloseable mob(String identifier, MobDrops drops) {
        Objects.requireNonNull(identifier, "identifier");
        Objects.requireNonNull(drops, "drops");
        if (mobs.putIfAbsent(identifier, drops) != null)
            throw new IllegalArgumentException("Drop table already registered: " + identifier);
        return () -> mobs.remove(identifier, drops);
    }
    public List<Stack> blockDrops(BlockChange change) {
        BlockDrops drops = blocks.get(change.oldState().identifier());
        return drops == null ? null : List.copyOf(drops.drops(change));
    }
    public List<Stack> mobDrops(World world, MobSpecies species) {
        MobDrops drops = mobs.get(species.identifier());
        return drops == null ? null : List.copyOf(drops.drops(world, species));
    }
    @FunctionalInterface public interface BlockDrops { List<Stack> drops(BlockChange change); }
    @FunctionalInterface public interface MobDrops { List<Stack> drops(World world, MobSpecies species); }
}
