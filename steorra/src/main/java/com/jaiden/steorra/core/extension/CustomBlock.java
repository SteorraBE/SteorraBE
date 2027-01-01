package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.event.*;
import com.jaiden.steorra.api.item.ItemBuilder;
import com.jaiden.steorra.api.world.*;
import com.jaiden.steorra.core.player.ItemRegistry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class CustomBlock {
    private final String id;
    private final String base;
    private final PluginData data;
    private final EventBus events;
    private final Set<World> worlds = ConcurrentHashMap.newKeySet();
    private final BlockChangeListener listener = this::changed;

    CustomBlock(String id, String base, PluginData data, EventBus events) {
        int index = ItemRegistry.materialIndex(base);
        if (index < 0 || !ItemRegistry.MATERIALS.get(index).block())
            throw new IllegalArgumentException("Expected a placeable block");
        this.id = id;
        this.base = base;
        this.data = data;
        this.events = events;
    }

    public String identifier() { return id; }
    public String base() { return base; }
    public ItemBuilder item() { return ItemBuilder.of(base).customId(id); }

    private String key(World w, BlockPosition p) {
        return "block." + w.id() + "." + p.x() + "." + p.y() + "." + p.z();
    }

    public boolean matches(World w, BlockPosition p) {
        return data.get(key(w,p)).filter(id::equals).isPresent()
                && w.blockState(p.x(), p.y(), p.z()).identifier().equals(base);
    }

    void watch(World w) {
        if (worlds.add(w)) w.addBlockChangeListener(listener);
    }

    void placed(BlockPlaceCompleteEvent event) {
        if (!event.customId().equals(id)) return;
        watch(event.world());
        for (var edit : event.edits())
            if (edit.newState().identifier().equals(base)) mark(event.world(), edit.position());
    }

    private void mark(World w, BlockPosition p) {
        if (!w.blockState(p.x(), p.y(), p.z()).identifier().equals(base)) return;
        data.put(key(w,p), id);
        events.call(new CustomBlockEvent(this, w, p, true));
    }

    public boolean place(World w, BlockPosition p) {
        if (data.closed() || w.closed() || !w.rules().contains(p.x(), p.z())
                || p.y() < w.settings().minY() || p.y() > w.settings().maxY()) return false;
        watch(w);
        var states = w.blockStates();
        int air = states.stateId(states.type("minecraft:air").defaultState());
        int block = states.stateId(states.type(base).defaultState());
        if (w.compareAndSetBlockStateId(p, air, block).isEmpty()) return false;
        mark(w,p);
        return true;
    }

    private void changed(BlockChange change) {
        if (data.closed() || !change.oldState().identifier().equals(base) || change.newState().identifier().equals(base)) return;
        String key = key(change.world(), change.position());
        if (data.get(key).filter(id::equals).isEmpty()) return;
        data.remove(key);
        events.call(new CustomBlockEvent(this, change.world(), change.position(), false));
    }

    void detach() {
        worlds.forEach(w -> w.removeBlockChangeListener(listener));
        worlds.clear();
    }
}
