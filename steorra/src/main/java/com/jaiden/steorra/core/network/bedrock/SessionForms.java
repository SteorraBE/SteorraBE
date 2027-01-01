package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.InventoryTransactionEvent;
import com.jaiden.steorra.api.event.PlayerScreenSelectEvent;
import com.jaiden.steorra.core.extension.PluginScreen;
import com.jaiden.steorra.api.nbt.CompoundTag;
import com.jaiden.steorra.api.nbt.StringTag;
import com.jaiden.steorra.core.gameplay.BuildingStorage.SignText;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.gameplay.Brewing;
import com.jaiden.steorra.core.gameplay.ChestPair;
import com.jaiden.steorra.core.gameplay.WorkstationOffer;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockForms;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.player.PlayerInventory;
import com.jaiden.steorra.core.player.SteorraPlayer;

import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;

final class SessionForms {
    private final BedrockSession session;

    private WorkstationMenu workstation;
    private int nextFormId;
    private PluginScreen pluginScreen;
    private CompletableFuture<OptionalInt> screenResult;
    private int pluginFormId;
    private SignEditor signEditor;

    SessionForms(BedrockSession session) {
        this.session = session;
    }

    private record WorkstationMenu(int id, long epoch, BlockPosition position, PlayerInventory inventory,
                                   List<WorkstationOffer> offers) {}

    void openBrewing(BlockPosition position) {
        if (session.inventory.hasOpenWindow() || session.movement.awaitingTeleport) return;
        workstation = null;
        var inventory = session.player.inventory();
        var offers = Brewing.offers(inventory);
        if (offers.isEmpty()) {
            session.commandSender.sendMessage("Hold a water bottle or potion. Bring blaze powder and a brewing ingredient.");
            return;
        }
        session.survival.setEating(null);
        session.projectiles.setDrawingBow(null);
        int id = ++nextFormId;
        workstation = new WorkstationMenu(id, session.locationEpoch(), position, inventory, offers);
        String title = "Brewing Stand";
        String content = "Each batch uses 1 blaze powder plus the listed ingredient. Up to 3 matching bottles.";
        var buttons = new java.util.StringJoiner(",");
        for (var offer : offers) buttons.add("{\"text\":\"" + offer.label() + "\"}");
        session.sendPacket(new BedrockForms.Request(id, "{\"type\":\"form\",\"title\":\"" + title
                + "\",\"content\":\"" + content + "\",\"buttons\":[" + buttons + "]}"), true);
    }

    private boolean validWorkstation(WorkstationMenu menu) {
        if (!session.buildingReady() || !session.player.takesSurvivalDamage() || menu.epoch() != session.locationEpoch() || session.movement.awaitingTeleport
                || session.inventory.hasOpenWindow() || session.player.inventory() != menu.inventory()
                || !BedrockBuilding.inReach(session.player, menu.position())) return false;
        return Brewing.STAND.equals(BlockAttachments.state(session.currentWorld, menu.position()).identifier());
    }

    void openSign(BlockPosition pos) {
        if (session.storage == null || !session.canBuild() || !session.player.alive()) return;
        var text = session.storage.sign(pos);
        if (text == null) return;
        signEditor = new SignEditor(++nextFormId, session.currentWorld, pos, text);
        session.sendPacket(signEditor.request(), true);
    }

    private void handleSignEdit(BedrockForms.Response response) {
        var editor = signEditor;
        signEditor = null;
        applySign(editor, SignEditor.parse(response.value()));
    }

    void blockSign(BlockPosition pos, CompoundTag tag) {
        var editor = signEditor;
        if (editor == null || !editor.position().equals(pos)) return;
        if (!(tag.value().get("FrontText") instanceof CompoundTag front)
                || !(front.value().get("Text") instanceof StringTag value)
                || value.value().indexOf(0xa7) >= 0) return;
        SignText text;
        try {
            text = new SignText(value.value());
        } catch (IllegalArgumentException invalid) {
            return;
        }
        signEditor = null;
        applySign(editor, text);
    }

    private void applySign(SignEditor editor, SignText text) {
        var pos = editor.position();
        if (text == null || session.storage == null || session.currentWorld != editor.world() || !session.canBuild()
                || !session.player.alive() || !session.chunks.isWatching(pos) || !BedrockBuilding.inReach(session.player, pos)
                || session.storage.sign(pos) != editor.original()
                || !BlockAttachments.sign(BlockAttachments.state(session.currentWorld, pos).identifier())) return;
        if (session.events() != null) {
            var event = new com.jaiden.steorra.api.event.PlayerSignEditEvent(session.player, session.currentWorld, pos,
                    editor.original().text(), text.text());
            session.events().call(event);
            if (event.isCancelled()) return;
        }
        if (session.currentWorld != editor.world() || session.player.world() != session.currentWorld || !session.canBuild()
                || !BedrockBuilding.inReach(session.player, pos) || !session.storage.editSign(pos, editor.original(), text)) return;
        if (session.playerTracker != null) session.playerTracker.signChanged(session.currentWorld, pos);
        else sendSign(pos);
    }

    void scheduleSignUpdate(World world, BlockPosition pos) {
        session.transport.execute(() -> {
            if (!session.transport.isClosed() && session.currentWorld == world && session.chunks.isWatching(pos)) sendSign(pos);
        });
    }

    void sendSign(BlockPosition pos) {
        var text = session.storage.sign(pos);
        if (text != null) session.sendPacket(new BedrockInventory.SignData(SessionInventory.networkPosition(pos), text.text()), true);
    }

    private void handleWorkstation(BedrockForms.Response response) {
        var menu = workstation;
        if (menu == null || menu.id() != response.id()) return;
        workstation = null;
        if (response.value() == null || !validWorkstation(menu)) return;
        int choice;
        try {
            choice = Integer.parseInt(response.value().trim());
        } catch (NumberFormatException ignored) {
            return;
        }
        if (choice < 0 || choice >= menu.offers().size()) return;
        var offer = menu.offers().get(choice);
        if (session.player.experience().level() < offer.levels()) {
            session.commandSender.sendMessage("You need " + offer.levels() + " experience levels.");
            return;
        }
        if (session.events() != null) {
            var event = new InventoryTransactionEvent(session.player, menu.inventory().contents(), offer.result());
            session.events().call(event);
            if (event.isCancelled() || !validWorkstation(menu)) return;
        }
        if (!session.player.commitWorkstation(menu.inventory(), offer.result(), offer.levels())) return;
        session.inventory.sendBuildingInventory(false);
        session.survival.sendExperience(session.player.inputTick());
        session.publishPlayerState();
        session.commandSender.sendMessage("Applied " + offer.label() + ".");
    }

    void show(SteorraPlayer actor, PluginScreen screen, CompletableFuture<OptionalInt> result) {
        session.transport.execute(() -> {
            if (result.isDone()) return;
            if (actor != session.player || !session.buildingReady() || session.transport.isClosed() || pluginScreen != null
                    || session.inventory.hasOpenWindow() || signEditor != null || workstation != null) {
                result.complete(OptionalInt.empty());
                return;
            }
            pluginScreen = screen;
            screenResult = result;
            result.whenComplete((value, error) -> {
                if (result.isCancelled()) session.transport.execute(() -> {
                    if (screenResult != result) return;
                    if (session.inventory.containerKind == SessionInventory.ContainerKind.PLUGIN) session.inventory.closeBlockInventory(true);
                    else finishScreen(-1);
                });
            });
            if (screen instanceof PluginScreen.Form form) {
                pluginFormId = ++nextFormId;
                session.sendPacket(FormPackets.buttons(pluginFormId, form), true);
            } else if (screen instanceof PluginScreen.Chest chest) {
                if (session.storage != null && session.canUseInventory() && BedrockBuilding.inReach(session.player, chest.anchor())
                        && BlockAttachments.CHEST.equals(BlockAttachments.state(session.currentWorld, chest.anchor()).identifier())
                        && ChestPair.find(session.currentWorld, chest.anchor()) == null)
                    session.inventory.openBlockInventory(chest.anchor(), SessionInventory.ContainerKind.PLUGIN);
                if (session.inventory.containerKind != SessionInventory.ContainerKind.PLUGIN) finishScreen(-1);
            }
        });
    }

    void finishScreen(int index) {
        var result = screenResult;
        var screen = pluginScreen;
        pluginScreen = null;
        screenResult = null;
        if (result == null || result.isDone()) return;
        if (!session.buildingReady()) index = -1;
        if (index >= 0 && session.events() != null) {
            var event = new PlayerScreenSelectEvent(session.player, screen, index);
            session.events().call(event);
            if (event.isCancelled()) index = -1;
        }
        result.complete(index < 0 ? OptionalInt.empty() : OptionalInt.of(index));
    }

    void handleResponse(BedrockForms.Response response) {
        if (pluginScreen instanceof PluginScreen.Form form && response.id() == pluginFormId) {
            int value = -1;
            if (response.value() != null) {
                try { value = Integer.parseInt(response.value().strip()); }
                catch (NumberFormatException ignored) {}
            }
            finishScreen(value >= 0 && value < form.buttons().size() ? value : -1);
        } else if (signEditor != null && response.id() == signEditor.id()) handleSignEdit(response);
        else handleWorkstation(response);
    }

    void closeSignEditor() {
        signEditor = null;
    }

    PluginScreen activeScreen() {
        return pluginScreen;
    }
}
