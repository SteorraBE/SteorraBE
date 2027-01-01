package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.MobManager.Mob;
import com.jaiden.steorra.core.network.bedrock.packet.ActorHealthPacket;
import com.jaiden.steorra.core.network.bedrock.packet.ActorEventPacket;
import com.jaiden.steorra.core.network.bedrock.packet.AddActorPacket;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PassiveActorDataPacket;
import com.jaiden.steorra.core.network.bedrock.packet.MoveActorAbsolutePacket;
import com.jaiden.steorra.core.network.bedrock.packet.RemoveActorPacket;
import com.jaiden.steorra.core.player.ChunkView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class BedrockMobView {
    private final Map<Long, Mob> visible = new HashMap<>();

    void refresh(List<Mob> cows, World world, ChunkView chunks, Consumer<BedrockPacket> send) {
        var next = new HashMap<Long, Mob>();
        for (Mob cow : cows) {
            if (cow.world() != world || !chunks.contains(cow.chunk())) continue;
            Mob previous = visible.get(cow.runtimeId());
            if (previous == null && cow.health() == 0) continue;
            next.put(cow.runtimeId(), cow);
            if (previous == null) {
                send.accept(new AddActorPacket(cow.runtimeId(), cow.species().identifier(),
                        cow.x(), cow.feetY(), cow.z(), cow.yaw(), cow.width(), cow.height(),
                        cow.health(), cow.maxHealth(), cow.baby(), cow.inLove()));
            } else {
                if (previous.x() != cow.x() || previous.z() != cow.z() || previous.feetY() != cow.feetY()
                        || previous.yaw() != cow.yaw()) {
                    send.accept(new MoveActorAbsolutePacket(cow.runtimeId(), cow.x(), cow.feetY(), cow.z(), cow.yaw()));
                }
                if (previous.health() != cow.health()) {
                    send.accept(new ActorHealthPacket(cow.runtimeId(), cow.health(), cow.maxHealth()));
                    send.accept(new ActorEventPacket(cow.runtimeId(), cow.health() == 0
                            ? ActorEventPacket.Type.DEATH : ActorEventPacket.Type.HURT));
                }
                if (cow.health() > 0 && (previous.baby() != cow.baby() || previous.inLove() != cow.inLove())) {
                    send.accept(new PassiveActorDataPacket(cow.runtimeId(), cow.width(), cow.height(), cow.baby(), cow.inLove()));
                    if (previous.baby() && !cow.baby()) {
                        send.accept(new ActorEventPacket(cow.runtimeId(), ActorEventPacket.Type.GROW_UP));
                    } else if (cow.inLove()) {
                        send.accept(new ActorEventPacket(cow.runtimeId(), ActorEventPacket.Type.IN_LOVE));
                    }
                }
            }
        }
        for (long id : visible.keySet()) {
            if (!next.containsKey(id)) send.accept(new RemoveActorPacket(id));
        }
        visible.clear();
        visible.putAll(next);
    }

    boolean sees(long runtimeId) {
        return visible.containsKey(runtimeId);
    }

    void despawn(Consumer<BedrockPacket> send) {
        for (long id : visible.keySet()) send.accept(new RemoveActorPacket(id));
        visible.clear();
    }

    void clear() {
        visible.clear();
    }
}
