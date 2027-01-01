package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.item.ItemDropTables;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldManager;
import com.jaiden.steorra.api.world.WorldService;
import com.jaiden.steorra.core.gameplay.BuildingStorage;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerTracker;
import com.jaiden.steorra.core.player.PlayerManager;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

public final class ExtensionBindings {
    final PlayerManager players;
    final WorldManager worlds;
    final BedrockPlayerTracker sessions;
    final ItemDropTables drops;
    final Function<World, BuildingStorage> storage;
    final Function<ExtensionScope, WorldService> lifecycle;
    final ConcurrentMap<String, Boolean> permissionDefaults = new ConcurrentHashMap<>();
    final java.util.concurrent.atomic.AtomicReference<NameTagProvider> nameTags =
            new java.util.concurrent.atomic.AtomicReference<>();
    final Set<String> customBlocks = ConcurrentHashMap.newKeySet();

    public ExtensionBindings(PlayerManager players, WorldManager worlds, BedrockPlayerTracker sessions,
                             ItemDropTables drops, Function<World, BuildingStorage> storage,
                             Function<ExtensionScope, WorldService> lifecycle) {
        this.players = players;
        this.worlds = worlds;
        this.sessions = sessions;
        this.drops = drops;
        this.storage = storage;
        this.lifecycle = lifecycle;
    }
}
