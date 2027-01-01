package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.extension.NameTagProvider;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerNameTagPacket;
import java.util.UUID;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerTracker.Snapshot;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerListPacket;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerSkinPacket;
import com.jaiden.steorra.core.network.bedrock.packet.RemoveActorPacket;
import com.jaiden.steorra.core.network.bedrock.packet.UpdatePlayerGameTypePacket;
import com.jaiden.steorra.core.player.ChunkView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class BedrockPlayerView {
    private final Map<Long, Snapshot> listed = new HashMap<>();
    private final Map<Long, Snapshot> visible = new HashMap<>();

    private final Map<Long, String> labels = new HashMap<>();
    private NameTagProvider previousProvider = NameTagProvider.DEFAULT;

    void refresh(List<Snapshot> players, long localId, World world, ChunkView chunks,
                 UUID viewer, NameTagProvider provider, long tick, Consumer<BedrockPacket> send) {
        Map<Long, Snapshot> present = new HashMap<>();
        Map<Long, Snapshot> withinView = new HashMap<>();
        for (Snapshot player : players) {
            if (player.world() != world || player.runtimeId() == localId) continue;
            present.put(player.runtimeId(), player);
            if (player.alive() && player.gameMode() != 6 && chunks.contains(player.position().chunk())) {
                withinView.put(player.runtimeId(), player);
            }
        }

        for (Snapshot previous : visible.values()) {
            if (!withinView.containsKey(previous.runtimeId())) {
                labels.remove(previous.runtimeId());
                send.accept(new RemoveActorPacket(previous.entry().uniqueId()));
            }
        }
        updateRoster(present, send);

        for (Snapshot player : withinView.values()) {
            Snapshot previous = visible.get(player.runtimeId());
            if (previous == null) {
                send.accept(player.addPlayer());
                if (player.armor().items().stream().anyMatch(item -> item.itemId() != 0)) send.accept(player.armor());
            } else {
                if (previous.gameMode() != player.gameMode()) {
                    send.accept(new UpdatePlayerGameTypePacket(player.gameMode(), player.entry().uniqueId(), 0));
                }
                if (!previous.position().equals(player.position())) send.accept(player.movePlayer(tick));
                if (!previous.metadata().equals(player.metadata())) send.accept(player.metadata());
                if (!previous.equipment().equals(player.equipment())) send.accept(player.equipment());
                if (!previous.armor().equals(player.armor())) send.accept(player.armor());
            }
            if (previous == null || previousProvider != provider) {
                var entry = player.entry();
                String label = provider.format(viewer, entry.uuid(), entry.username());
                if (label == null || label.isBlank() || label.length() > 128) label = entry.username();
                String before = labels.getOrDefault(player.runtimeId(), entry.username());
                if (!before.equals(label)) {
                    send.accept(new PlayerNameTagPacket(player.runtimeId(), label, tick));
                    labels.put(player.runtimeId(), label);
                }
            }
        }
        previousProvider = provider;
        visible.clear();
        visible.putAll(withinView);
    }

    private void updateRoster(Map<Long, Snapshot> present, Consumer<BedrockPacket> send) {
        List<PlayerListPacket.Entry> removed = new ArrayList<>();
        List<PlayerListPacket.Entry> added = new ArrayList<>();
        for (Snapshot before : listed.values()) {
            if (!present.containsKey(before.runtimeId())) removed.add(before.entry());
        }
        for (Snapshot player : present.values()) {
            var before = listed.get(player.runtimeId());
            if (before == null) added.add(player.entry());
            else if (before.entry().skin() != player.entry().skin())
                send.accept(new PlayerSkinPacket(
                        player.entry().uuid(), player.entry().skin()));
        }
        if (!removed.isEmpty()) send.accept(new PlayerListPacket(removed, false));
        for (int i = 0; i < added.size(); i += 8)
            send.accept(new PlayerListPacket(added.subList(i, Math.min(i + 8, added.size())), true));
        listed.clear();
        listed.putAll(present);
    }

    void move(Snapshot current, long tick, Consumer<BedrockPacket> send) {
        var previous = visible.get(current.runtimeId());
        if (previous == null || !current.sameAppearanceAndChunk(previous)
                || previous.position().equals(current.position())) return;
        send.accept(current.movePlayer(tick));
        visible.put(current.runtimeId(), current);
    }

    boolean sees(long runtimeId) {
        return visible.containsKey(runtimeId);
    }

    void despawn(Consumer<BedrockPacket> send) {
        for (var actor : visible.values()) send.accept(new RemoveActorPacket(actor.entry().uniqueId()));
        labels.clear();
        visible.clear();
    }

    void clear() {
        listed.clear();
        visible.clear();
        labels.clear();
        previousProvider = NameTagProvider.DEFAULT;
    }
}
