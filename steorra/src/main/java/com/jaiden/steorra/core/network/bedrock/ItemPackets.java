package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.api.nbt.*;
import com.jaiden.steorra.api.item.*;
import com.jaiden.steorra.core.gameplay.Crop;
import com.jaiden.steorra.core.gameplay.WheatFarming;
import com.jaiden.steorra.core.player.ItemRegistry;
import java.util.List;
import java.util.ArrayList;

final class ItemPackets {
    private ItemPackets() {}

    static ItemMetadata metadata(BedrockInventory.ItemStack item) {
        return ItemMetadataCodec.fromBedrockTag(item.itemData());
    }

    static BedrockInventory.ItemStack stack(int id, int count, int variant, int block, int damage, ItemMetadata data) {
        var tag = damage == 0 && data.equals(ItemMetadata.EMPTY)
                ? CompoundTag.empty() : ItemMetadataCodec.toBedrockTag(data, damage);
        return new BedrockInventory.ItemStack(id, count, variant, block, damage, tag);
    }

    static BedrockInventory.ItemRegistry registry() {
        var entries = new ArrayList<BedrockInventory.ItemDefinition>();
        var nativeItems = NativeItemRegistry.global().entries();
        for (var material : ItemRegistry.MATERIALS) {
            var crop = Crop.fromSeed(material.identifier());
            boolean componentsPresent = material.edible() || crop != null;
            CompoundTag definition = CompoundTag.empty();
            if (componentsPresent) {
                var components = CompoundTag.builder();
                if (material.edible()) {
                    var food = CompoundTag.builder().putBoolean("can_always_eat", false)
                            .putInt("nutrition", material.nutrition())
                            .putFloat("saturation_modifier", material.saturation() / (2 * material.nutrition())).build();
                    components.put("minecraft:food", food)
                            .putInt("minecraft:use_duration", material.identifier().equals("minecraft:dried_kelp") ? 16 : 32);
                }
                if (crop != null) {
                    var soils = new ListTag(NbtType.STRING, List.of(new StringTag(WheatFarming.FARMLAND),
                            new StringTag("minecraft:grass_block"), new StringTag("minecraft:dirt")));
                    components.put("minecraft:seed", CompoundTag.builder().putString("crop_result", crop.block)
                            .put("plant_at", soils).putBoolean("plant_at_any_solid_surface", false)
                            .putString("plant_at_face", "up").build());
                }
                definition = CompoundTag.builder().put("components", components.build()).build();
            }
            entries.add(new BedrockInventory.ItemDefinition(material.identifier(), material.itemId(), false,
                    componentsPresent ? 0 : 2, definition));
        }
        for (var item : nativeItems) {
            var components = CompoundTag.builder()
                    .putString("minecraft:icon", "steorra_placeholder")
                    .putInt("minecraft:max_stack_size", item.maxStackSize()).build();
            entries.add(new BedrockInventory.ItemDefinition(item.identifier(), item.runtimeId(), true, 1,
                    CompoundTag.builder().put("components", components).build()));
        }
        return new BedrockInventory.ItemRegistry(entries);
    }
}
