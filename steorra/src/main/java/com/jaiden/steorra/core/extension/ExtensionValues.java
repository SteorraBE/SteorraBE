package com.jaiden.steorra.core.extension;

import com.jaiden.steorra.api.item.ItemMetadata;
import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.nbt.NbtFormat;
import com.jaiden.steorra.api.nbt.NbtIo;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.extension.Gameplay;
import com.jaiden.steorra.extension.Item;
import com.jaiden.steorra.extension.Players;
import com.jaiden.steorra.extension.Worlds;
import java.util.Base64;

final class ExtensionValues {
    private ExtensionValues() {}

    static Players.Player player(SteorraPlayer p) {
        return new Players.Player(p.uniqueId(), p.username(), p.xuid(), p.world().name(),
                p.x(), p.y(), p.z(), p.health(), p.gameMode(), item(p.heldItem()));
    }

    static BlockPosition block(Worlds.Position p) { return new BlockPosition(p.x(), p.y(), p.z()); }

    static Worlds.Position position(String world, BlockPosition p) {
        if (p == null) return null;
        return new Worlds.Position(world, p.x(), p.y(), p.z());
    }

    static Gameplay.Location location(com.jaiden.steorra.api.event.PlayerLocation p) {
        return new Gameplay.Location(p.world().name(), p.x(), p.y(), p.z(), p.yaw(), p.pitch());
    }

    static Gameplay.Inventory inventory(com.jaiden.steorra.core.player.BuildingInventory inventory) {
        return new Gameplay.Inventory(inventory.slots().stream().map(ExtensionValues::item).toList(),
                item(inventory.cursor()));
    }

    static java.util.List<Gameplay.Edit> edits(String world,
            java.util.List<com.jaiden.steorra.api.event.PlayerBlockPlaceEvent.Edit> edits) {
        return edits.stream().map(e -> new Gameplay.Edit(position(world, e.position()),
                e.previousState().identifier(), e.newState().identifier())).toList();
    }

    static Stack stack(Item i) {
        if (i.count() == 0) return Stack.EMPTY;
        var meta = new ItemMetadata(i.customId(), i.name(), i.lore(), tag(i.persistentData()), tag(i.customNbt()),
                i.enchantments(), i.glow(), i.unbreakable(), i.durability(), i.uniqueId(), i.stackLimit());
        return new Stack(ItemRegistry.materialIndex(i.material()), i.count(), i.damage(), meta);
    }

    static Item item(Stack stack) {
        if (stack.count() == 0) return Item.EMPTY;
        var m = stack.metadata();
        return new Item(ItemRegistry.MATERIALS.get(stack.materialIndex()).identifier(), stack.count(),
                stack.damage(), m.customId(), m.name(), m.lore(), m.enchantments(), m.glow(), m.unbreakable(),
                m.maxDurability(), m.uniqueId(), m.maxStackSize(), encode(m.persistentData()), encode(m.customNbt()));
    }

    private static CompoundTag tag(String text) {
        if (text.isEmpty()) return CompoundTag.empty();
        return (CompoundTag) NbtIo.read(Base64.getDecoder().decode(text), NbtFormat.LITTLE_ENDIAN).root();
    }

    private static String encode(CompoundTag tag) {
        if (tag.equals(CompoundTag.empty())) return "";
        return Base64.getEncoder().encodeToString(NbtIo.writeUnnamed(tag, NbtFormat.LITTLE_ENDIAN));
    }
}
