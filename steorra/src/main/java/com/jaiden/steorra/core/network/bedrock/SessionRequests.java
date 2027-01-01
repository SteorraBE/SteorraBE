package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.network.NetworkPolicy;
import com.jaiden.steorra.core.network.bedrock.packet.*;
import com.jaiden.steorra.core.network.bedrock.packet.ClientRequests.*;

final class SessionRequests {
    private final BedrockSession session;
    private final NetworkPolicy.Bucket replies = new NetworkPolicy.Bucket(24, 1);
    private final NetworkPolicy.Bucket notices = new NetworkPolicy.Bucket(2, 5);
    private final NetworkPolicy.Bucket settings = new NetworkPolicy.Bucket(5, 1);
    private volatile int fps;
    private volatile long measured;
    private Options preferences = new Options(null, null);

    synchronized Options preferences() { return preferences; }

    private synchronized void updatePreferences(Options options) {
        preferences = new Options(options.graphics() == null ? preferences.graphics() : options.graphics(),
                options.profanity() == null ? preferences.profanity() : options.profanity());
    }

    SessionRequests(BedrockSession session) { this.session = session; }

    String performance() {
        return measured != 0 && System.nanoTime() - measured < 30_000_000_000L
                ? " | Client FPS " + fps : "";
    }

    void handle(ClientRequests request) {
        if (request instanceof Control control && control.action() == Action.DISCONNECT) {
            session.transport.close("Client disconnected");
            return;
        }
        if (request instanceof Control control && control.action() == Action.NOTICE) return;
        if (!session.buildingReady() || !replies.take(1, System.nanoTime())) return;
        switch (request) {
            case DefaultMode ignored -> {
                var level = WorldPackets.forWorld(session.currentWorld.settings());
                session.sendPacket(new DefaultMode(level.levelGameType()), true);
            }
            case SettingsCommand command -> {
                if (settings.take(1, System.nanoTime())) session.handleCommand(command.command(), command.silent());
            }
            case Control control -> control(control);
            case PickActor pick -> session.inventory.pickActor(pick);
            case InventoryOpen open -> {
                if (open.window() == BedrockInventory.PLAYER_INVENTORY && open.type() == BedrockInventory.INVENTORY_WINDOW_TYPE
                        && (open.entity() == -1 || open.entity() == 0 || open.entity() == session.player.entityUniqueId())) {
                    session.inventory.handleInteract(new InteractPacket(InteractPacket.ACTION_OPEN_INVENTORY,
                            session.player.entityRuntimeId(), null));
                }
            }
            case Npc npc -> {
                if (npc.action() == 6 && session.playerTracker != null) session.combat.openNpc(npc.id());
            }
            case OpenSign sign -> {
                if (!reachable(sign.pos()) || session.inventory.hasOpenWindow() || !session.canBuild()) return;
                var state = BlockAttachments.state(session.currentWorld, sign.pos());
                if (!BlockAttachments.sign(state.identifier())) return;
                if (sign.front() && session.building.allowInteract(sign.pos(), state)) session.forms.openSign(sign.pos());
                else session.forms.sendSign(sign.pos());
            }
            case BlockData block -> {
                if (!reachable(block.pos())) return;
                if (BlockAttachments.sign(BlockAttachments.state(session.currentWorld, block.pos()).identifier())) {
                    session.forms.blockSign(block.pos(), block.tag());
                    session.forms.sendSign(block.pos());
                } else session.inventory.sendChestData(block.pos());
            }
            case Filter filter -> {
                if (!filter.response() && filter.text().codePoints().noneMatch(c -> Character.isISOControl(c) && c != 10))
                    session.sendPacket(new Filter(filter.text(), true), true);
            }
            case Chat chat -> {
                if (chat.local()) session.handleText(TextPacket.chat(session.player.username(), chat.text(), session.player.xuid()));
                else unavailable("Managed chat rooms");
            }
            case Tracking tracking -> {
                if (tracking.action() == 0) session.sendPacket(new MissingTracking(tracking.id()), true);
            }
            case Structure structure -> session.sendPacket(new MissingStructure(structure.name(), structure.action()), true);
            case Music music -> session.sendPacket(new MissingMusic(music.id()), true);
            case Terrain terrain -> session.sendPacket(new MissingTerrain(terrain,
                    terrain.dimension() != session.currentWorld.settings().dimensionId()), true);
            case Options options -> updatePreferences(options);
            case Diagnostics data -> {
                if (data.fps() > 0 && data.fps() <= 10000 && Float.isFinite(data.clientTick())) {
                    fps = Math.round(data.fps());
                    measured = System.nanoTime();
                }
            }
            case MissingTracking ignored -> throw new IllegalArgumentException("Outbound tracking reply");
            case MissingStructure ignored -> throw new IllegalArgumentException("Outbound structure reply");
            case MissingMusic ignored -> throw new IllegalArgumentException("Outbound music reply");
            case MissingTerrain ignored -> throw new IllegalArgumentException("Outbound terrain reply");
        }
    }

    private boolean reachable(BlockPosition pos) {
        return pos != null && session.storage != null && session.chunks.isWatching(pos)
                && BedrockBuilding.inReach(session.player, pos);
    }

    private void control(Control request) {
        switch (request.action()) {
            case COMMANDS -> session.sendPacket(new SetCommandsEnabledPacket(true), true);
            case MODE -> session.sendCurrentGameMode();
            case ABILITIES -> session.sendAbilities();
            case DIFFICULTY -> session.sendPacket(new SetDifficultyPacket(
                    WorldPackets.forWorld(session.currentWorld.settings()).difficulty()), true);
            case BLOCK -> {
                if (reachable(request.pos())) session.chunks.sendAuthoritativeBlock(request.pos());
                unavailable(request.feature());
            }
            case INVENTORY -> {
                if (settings.take(1, System.nanoTime())) session.inventory.sendBuildingInventory(false);
                unavailable(request.feature());
            }
            case UNSUPPORTED -> unavailable(request.feature());
            case DISCONNECT, NOTICE -> { }
        }
    }

    private void unavailable(String feature) {
        if (notices.take(1, System.nanoTime())) session.sendPacket(TextPacket.raw(feature + " unavailable on this server."), true);
    }
}
