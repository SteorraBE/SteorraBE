package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.bedrock.packet.StartGamePacket;
import com.jaiden.steorra.core.network.bedrock.packet.StartGamePacket.*;

import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.nbt.NbtFormat;
import com.jaiden.steorra.api.nbt.NbtIo;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.world.WorldSettings;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.network.bedrock.BedrockProtocol;

import java.util.Objects;
import java.util.UUID;

final class WorldPackets {
    private WorldPackets() {}

    public static StartGamePacket forWorld(World world,
                                           long uniqueEntityId,
                                           long runtimeEntityId,
                                           long currentTick,
                                           int gameMode,
                                           float positionX,
                                           float positionY,
                                           float positionZ,
                                           float pitch,
                                           float yaw) {
        Objects.requireNonNull(world, "world");
        if (uniqueEntityId <= 0 || runtimeEntityId <= 0) {
            throw new IllegalArgumentException("Entity IDs must be positive");
        }
        if (gameMode < 0 || gameMode > 6) throw new IllegalArgumentException("Invalid game mode " + gameMode);
        if (!Float.isFinite(positionX) || !Float.isFinite(positionY) || !Float.isFinite(positionZ)
                || !Float.isFinite(pitch) || !Float.isFinite(yaw)) {
            throw new IllegalArgumentException("Player position and rotation must be finite");
        }
        WorldSettings worldSettings = world.settings();
        return new StartGamePacket(
                uniqueEntityId,
                runtimeEntityId,
                gameMode,
                positionX,
                positionY,
                positionZ,
                pitch,
                yaw,
                forWorld(worldSettings, world.rules().daylightCycle() ? -1 : world.dayTime(), world.weather()),
                world.id().toString(),
                world.name(),
                "",
                false,
                new MovementSettings(20, true),
                currentTick,
                0,
                "",
                false,
                "Steorra " + Server.VERSION,
                emptyNetworkCompound(),
                0L,
                new UUID(0L, 0L),
                false,
                true,
                new NetworkPermissions(false),
                new Telemetry("", "", world.id().toString(), "")
        );
    }

    private static byte[] emptyNetworkCompound() {
        return NbtIo.writeUnnamed(CompoundTag.empty(), NbtFormat.NETWORK);
    }

    public static LevelSettings forWorld(WorldSettings world) {
        return forWorld(world, -1, World.Weather.CLEAR);
    }

    private static LevelSettings forWorld(WorldSettings world, int stopTime, World.Weather weather) {
        Objects.requireNonNull(world, "world");
        BlockPosition spawn = world.spawn();
        return new LevelSettings(
                world.seed(),
                0,
                "",
                world.dimensionId(),
                1,
                0,
                false,
                1,
                spawn.x(),
                spawn.y(),
                spawn.z(),
                true,
                0,
                false,
                false,
                stopTime,
                0,
                false,
                "",
                weather == World.Weather.CLEAR ? 0F : 1F,
                weather == World.Weather.THUNDER ? 1F : 0F,
                false,
                true,
                true,
                0,
                0,
                true,
                false,
                false,
                false,
                false,
                1,
                4,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                false,
                BedrockProtocol.MINECRAFT_VERSION,
                0,
                0,
                false,
                "",
                "",
                null,
                0,
                false,
                0,
                false
        );
    }

}
