package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.network.NetworkPolicy;
import com.jaiden.steorra.core.network.bedrock.packet.ActorEventPacket;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerSkinPacket;
import com.jaiden.steorra.core.network.bedrock.packet.LevelSoundEventPacket;
import com.jaiden.steorra.core.network.bedrock.packet.EmoteListPacket;
import com.jaiden.steorra.core.network.bedrock.packet.EmotePacket;
import com.jaiden.steorra.core.network.bedrock.packet.NetworkStackLatencyPacket;
import com.jaiden.steorra.core.network.bedrock.packet.RequestAbilityPacket;

final class SessionClient {
    private final BedrockSession session;
    final ClientLatency latencyMonitor = new ClientLatency();
    private final NetworkPolicy.Bucket pings = new NetworkPolicy.Bucket(4, 1);
    private final NetworkPolicy.Bucket abilities = new NetworkPolicy.Bucket(8, 1);
    private final NetworkPolicy.Bucket emotes = new NetworkPolicy.Bucket(4, 2);
    private final NetworkPolicy.Bucket skins = new NetworkPolicy.Bucket(2, 10);
    private final NetworkPolicy.Bucket actorEvents = new NetworkPolicy.Bucket(12, 1);
    private final NetworkPolicy.Bucket sounds = new NetworkPolicy.Bucket(12, 1);
    PlayerSkinPacket.Skin skin;
    volatile EmoteListPacket equipped;
    private boolean flying;
    private final NetworkPolicy.Bucket armorChanges = new NetworkPolicy.Bucket(4, 1);
    private boolean armorHidden;

    boolean armorHidden() { return armorHidden; }

    void setArmorHidden(boolean hidden) {
        var data = session.movement.lastActorData;
        if (data == null || !session.buildingReady() || hidden == armorHidden
                || !armorChanges.take(1, System.nanoTime())) return;
        armorHidden = hidden;
        session.movement.syncPlayerMetadata(data.sprinting(), data.breathing());
        session.publishPlayerState();
    }

    SessionClient(BedrockSession session) { this.session = session; }

    boolean allowSkinChange() {
        return session.buildingReady() && skins.take(1, System.nanoTime());
    }

    void changeSkin(PlayerSkinPacket change) {
        if (!session.player.uniqueId().equals(change.uuid())) return;
        skin = change.skin();
        session.publishPlayerState();
    }

    void actorEvent(ActorEventPacket event) {
        if (!session.buildingReady() || event.runtimeId() != session.player.entityRuntimeId()
                || event.fireAt() != null || session.inventory.hasOpenWindow()) return;
        var held = session.player.heldItem();
        if (held.count() == 0) return;
        var material = ItemRegistry.MATERIALS.get(held.materialIndex());
        switch (event.type()) {
            case FEED -> {
                if (!material.edible() || !session.survival.usingHeldConsumable()) return;
                var item = BedrockBuilding.stack(session.player, session.player.selectedSlot(), session.blockRuntimeIds);
                int expected = (item.itemId() << 16) | (item.metadata() & 0xffff);
                if (expected == 0 || event.data() != expected) return;
            }
            case DRINK_POTION -> {
                if (event.data() != 0 || material.itemId() != ItemRegistry.POTION_ID
                        || !session.survival.usingHeldConsumable()) return;
            }
            case DRINK_MILK -> {
                if (event.data() != 0 || !material.identifier().equals("minecraft:milk_bucket")) return;
            }
            default -> { return; }
        }
        if (!actorEvents.take(1, System.nanoTime())) return;
        session.sendPacket(event, true);
        if (session.playerTracker != null) session.playerTracker.relayVisible(session, event);
    }

    void sound(LevelSoundEventPacket request) {
        if (!session.buildingReady() || session.playerTracker == null || request.global() || request.fireAt() != null
                || !sounds.take(1, System.nanoTime())) return;
        var actor = session.player;
        if (request.uniqueId() != -1 && request.uniqueId() != 0 && request.uniqueId() != actor.entityUniqueId()) return;
        switch (request.sound()) {
            case "attack", "attack.nodamage", "attack.strong", "jump", "swim", "step" -> { }
            case "eat" -> { if (!session.survival.isEating()) return; }
            default -> { return; }
        }
        var pos = new LevelSoundEventPacket.Position(actor.x(), actor.y() - BedrockProtocol.PLAYER_POSITION_OFFSET, actor.z());
        session.playerTracker.relayVisible(session, new LevelSoundEventPacket(request.sound(), pos, -1,
                "minecraft:player", false, false, actor.entityUniqueId(), null));
    }

    void latency(NetworkStackLatencyPacket ping) {
        if (session.state() != BedrockSession.State.PLAY) return;
        long now = System.nanoTime();
        if (!ping.fromServer()) latencyMonitor.reply(ping.timestamp(), now);
        else if (pings.take(1, now)) session.sendPacket(new NetworkStackLatencyPacket(ping.timestamp(), false), true);
    }

    boolean flying() {
        return session.player.gameMode() == 6 || (session.player.gameMode() == 1 && flying);
    }

    void resetFlight() { flying = false; }

    void ability(RequestAbilityPacket request) {
        if (request.ability() == RequestAbilityPacket.FLYING && request.valueType() == RequestAbilityPacket.BOOLEAN)
            flight(request.enabled());
        else if (session.buildingReady() && abilities.take(1, System.nanoTime())) session.sendAbilities();
    }

    void flight(boolean requested) {
        if (!session.buildingReady() || !abilities.take(1, System.nanoTime())) return;
        flying = requested && session.player.gameMode() == 1;
        session.sendAbilities();
    }

    void equipEmotes(EmoteListPacket list) {
        if (session.player == null || session.player.entityRuntimeId() != list.runtimeId()
                || (session.state() != BedrockSession.State.PLAY && session.state() != BedrockSession.State.AWAITING_START_GAME)
                || list.equals(equipped) || !emotes.take(1, System.nanoTime())) return;
        equipped = list;
        if (session.playerTracker != null) session.playerTracker.relayVisible(session, list);
    }

    void emote(EmotePacket request) {
        if (!session.buildingReady() || session.playerTracker == null || session.player.gameMode() == 6
                || session.player.entityRuntimeId() != request.runtimeId() || request.durationTicks() < 0
                || request.durationTicks() > 1200 || !emotes.take(1, System.nanoTime())) return;
        int flags = EmotePacket.SERVER | (request.flags() & EmotePacket.MUTE_ANNOUNCEMENT);
        session.playerTracker.relayVisible(session, new EmotePacket(session.player.entityRuntimeId(), request.emoteId(),
                request.durationTicks(), session.player.xuid(), "", flags));
    }
}
