package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.BedrockPlayerTracker.Projectile;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerTracker.Snapshot;
import com.jaiden.steorra.api.item.ItemBuilder;
import com.jaiden.steorra.core.gameplay.EquipmentWorkstation;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory.ItemStack;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerCollision;

import java.util.concurrent.ThreadLocalRandom;

record FishingHook(Projectile body, int slot, ItemStack rod, int waitTicks, int biteTicks) {
    static FishingHook cast(long id, Snapshot owner, float yaw, float pitch) {
        double angle = Math.toRadians(yaw);
        double tilt = Math.toRadians(pitch);
        float horizontal = (float) Math.cos(tilt) * 1.15F;
        var pos = owner.position();
        var body = new Projectile(id, owner.world(), owner.runtimeId(), pos.x(), pos.y() - 0.1F, pos.z(),
                -(float) Math.sin(angle) * horizontal, -(float) Math.sin(tilt) * 1.15F,
                (float) Math.cos(angle) * horizontal, 0, 0, null, 0, 0, false);
        return new FishingHook(body, owner.equipment().hotbarSlot(), owner.equipment().item(), 0, 0);
    }

    boolean valid(Snapshot owner) {
        if (owner == null || !owner.alive() || owner.world() != body.world() || body.world().closed()
                || owner.runtimeId() != body.ownerId() || owner.equipment().hotbarSlot() != slot
                || rod.itemId() != ItemRegistry.FISHING_ROD_ID || !owner.equipment().item().equals(rod)) return false;
        var pos = owner.position();
        float dx = pos.x() - body.x(), dy = pos.y() - body.y(), dz = pos.z() - body.z();
        return dx * dx + dy * dy + dz * dz <= 32 * 32
                && body.world().loadedChunk((int) Math.floor(body.x()) >> 4, (int) Math.floor(body.z()) >> 4).isPresent();
    }

    float displayY() { return body.y() - (biteTicks > 0 ? 0.25F : 0); }

    boolean inWater() {
        return PlayerCollision.submergedWithoutAir(body.world(), body.x(), body.y() - 0.04, body.z());
    }

    FishingHook tick() {
        if (waitTicks > 0 || biteTicks > 0) {
            if (!inWater()) return null;
            if (waitTicks > 1) return new FishingHook(body, slot, rod, waitTicks - 1, 0);
            if (waitTicks == 1) return new FishingHook(body, slot, rod, 0, 40);
            if (biteTicks > 1) return new FishingHook(body, slot, rod, 0, biteTicks - 1);
            return waiting(body);
        }
        if (body.age() >= 100) return null;
        var trace = new ProjectileTrace(body);
        double time = Math.min(1, trace.waterEntry());
        if (trace.outside(time) || !trace.orderedHits().isEmpty() && trace.orderedHits().getFirst().time() <= time)
            return null;
        if (trace.wet(time)) {
            double inside = Math.min(1, time + 0.001);
            return waiting(move(trace, inside, 0, 0, 0));
        }
        return new FishingHook(move(trace, 1, body.velocityX() * 0.92F, body.velocityY() * 0.92F - 0.05F,
                body.velocityZ() * 0.92F), slot, rod, 0, 0);
    }

    private Projectile move(ProjectileTrace trace, double time, float vx, float vy, float vz) {
        return new Projectile(body.id(), body.world(), body.ownerId(), trace.x(time), trace.y(time), trace.z(time),
                vx, vy, vz, 0, body.age() + 1, null, 0, 0, false);
    }

    private int level(String key) {
        var enchants = ItemPackets.metadata(rod).enchantments();
        return Math.min(3, enchants.getOrDefault("minecraft:" + key, enchants.getOrDefault(key, 0)));
    }

    static int delay(int baseTicks, int lure) {
        return Math.max(40, baseTicks - 40 * lure);
    }

    private FishingHook waiting(Projectile floating) {
        int ticks = delay(ThreadLocalRandom.current().nextInt(100, 401), level("lure"));
        return new FishingHook(floating, slot, rod, ticks, 0);
    }

    Stack loot() {
        var random = ThreadLocalRandom.current();
        return loot(random.nextInt(100), random.nextInt(100), level("luck_of_the_sea"));
    }

    static Stack loot(int roll, int pick, int luck) {
        if (roll < 5 + 2 * luck) {
            if (pick < 25) return ItemBuilder.of("minecraft:bow").damage(180).enchant("minecraft:power", 2).build();
            if (pick < 50) return ItemBuilder.of("minecraft:fishing_rod").damage(25).enchant("minecraft:lure", 2).build();
            return EquipmentWorkstation.fishingBook(pick - 50);
        }
        if (roll >= 90 + 2 * luck) {
            String junk = switch (pick / 20) {
                case 0 -> "stick";
                case 1 -> "bowl";
                case 2 -> "leather";
                case 3 -> "bone";
                default -> "rotten_flesh";
            };
            return ItemBuilder.of("minecraft:" + junk).build();
        }
        return ItemBuilder.of(pick < 65 ? "minecraft:cod" : pick < 95 ? "minecraft:salmon" : "minecraft:tropical_fish").build();
    }
}
