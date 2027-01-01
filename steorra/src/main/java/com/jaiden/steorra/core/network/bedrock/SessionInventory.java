package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.InventoryCloseEvent;
import com.jaiden.steorra.api.event.InventoryMoveItemEvent;
import com.jaiden.steorra.api.event.InventoryOpenEvent;
import com.jaiden.steorra.api.event.InventoryTransactionEvent;
import com.jaiden.steorra.api.event.ItemCraftEvent;
import com.jaiden.steorra.api.event.PlayerArmorChangeEvent;
import com.jaiden.steorra.api.event.PlayerHotbarChangeEvent;
import com.jaiden.steorra.api.event.PlayerItemDropEvent;
import com.jaiden.steorra.api.item.EnchantmentRegistry;
import com.jaiden.steorra.api.plugin.PluginScreen;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.gameplay.Bucket;
import com.jaiden.steorra.core.gameplay.ChestPair;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.core.gameplay.FurnaceState;
import com.jaiden.steorra.core.gameplay.HopperTransfers;
import com.jaiden.steorra.core.network.NetworkPolicy;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.InteractPacket;
import com.jaiden.steorra.core.network.bedrock.packet.BlockPickRequestPacket;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.BuildingHotbar;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.SurvivalSlots;

import java.util.ArrayList;
import java.util.List;

final class SessionInventory {
    private final BedrockSession session;
    final SessionWorkstations station;

    private boolean inventoryCorrectionPending;
    private final NetworkPolicy.Bucket inventoryCorrections = new NetworkPolicy.Bucket(2, 1);
    private final NetworkPolicy.Bucket transactions = new NetworkPolicy.Bucket(80, 1);
    boolean playerInventoryOpen;
    private int lastWindowId;
    BlockPosition openContainer;
    private ChestPair openPair;
    int containerId;
    List<BuildingInventory.Stack> sentBlockContents;
    ContainerKind containerKind;
    FurnaceState sentFurnace;

    SessionInventory(BedrockSession session) {
        this.session = session;
        station = new SessionWorkstations(session);
    }

    BedrockInventory.FurnaceOptions furnaceOptions;
    BedrockInventory.ScreenOptions options = new BedrockInventory.ScreenOptions();
    private BedrockInventory.ScreenOptions otherOptions = new BedrockInventory.ScreenOptions();
    private final NetworkPolicy.Bucket picks = new NetworkPolicy.Bucket(8, 1);

    void selectScreenOptions(int previous, int next) {
        if ((previous == 1) == (next == 1)) return;
        var saved = options;
        options = otherOptions;
        otherOptions = saved;
    }

    void handleInteract(InteractPacket packet) {
        if (session.state() != BedrockSession.State.PLAY) {
            throw new IllegalArgumentException("Interact received in state " + session.state());
        }
        if (session.pendingWorldChange != null) return;
        InteractPacket.Position position = packet.position();
        if (position != null && (!Float.isFinite(position.x())
                || !Float.isFinite(position.y()) || !Float.isFinite(position.z()))) {
            throw new IllegalArgumentException("Interact contains a non-finite position");
        }
        if (packet.action() == InteractPacket.ACTION_NPC_OPEN && session.buildingReady()) {
            session.combat.openNpc(packet.targetRuntimeId());
            return;
        }
        if (packet.action() != InteractPacket.ACTION_OPEN_INVENTORY || !session.buildingReady()
                || (packet.targetRuntimeId() != 0 && packet.targetRuntimeId() != session.player.entityRuntimeId())
                || !session.canUseInventory() || openContainer != null || playerInventoryOpen) return;

        var inventoryPosition = new BlockPosition((int) Math.floor(session.player.x()),
                (int) Math.floor(session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET),
                (int) Math.floor(session.player.z()));
        if (session.events() != null) {
            var event = new InventoryOpenEvent(session.player, session.currentWorld, inventoryPosition, "PLAYER");
            session.events().call(event);
            if (event.isCancelled()) return;
        }

        session.survival.setEating(null);
        playerInventoryOpen = true;
        var positionOnOpen = new BedrockBinary.BlockPosition(
                (int) Math.floor(session.player.x()), (int) Math.floor(session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET),
                (int) Math.floor(session.player.z()));
        session.sendPacket(options, true);
        session.sendPacket(new BedrockInventory.OpenPlayerInventory(positionOnOpen), true);
        if (session.player.activeInventory().cursor().count() != 0) sendCursor(session.player.activeInventory());
        if (session.player.takesSurvivalDamage()) sendCraftingGrid();
    }

    void closeInventory(BedrockInventory.CloseContainer packet) {
        if (openContainer != null && (packet.id() == containerId || packet.id() == 0xFF)) {
            closeBlockInventory(false);
            return;
        }
        if (!playerInventoryOpen) {
            if (packet.id() == lastWindowId && lastWindowId != 0) {
                session.sendPacket(new BedrockInventory.CloseContainer(packet.id(), packet.type(), false), true);
            }
            return;
        }
        if (packet.id() != BedrockInventory.PLAYER_INVENTORY && packet.id() != 0xFF) return;
        playerInventoryOpen = false;
        if (session.events() != null) session.events().call(new InventoryCloseEvent(session.player, session.currentWorld,
                new BlockPosition((int) Math.floor(session.player.x()),
                        (int) Math.floor(session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET),
                        (int) Math.floor(session.player.z())), "PLAYER"));
        session.sendPacket(new BedrockInventory.CloseContainer(BedrockInventory.PLAYER_INVENTORY,
                BedrockInventory.INVENTORY_WINDOW_TYPE, false), true);
        settleWindow(2, true);
    }

    void handleHotbarSelection(int slot, int container) {
        if (!session.buildingReady() || !session.canUseInventory() || container != BedrockInventory.PLAYER_INVENTORY) return;
        if (!BuildingHotbar.validSlot(slot)) {
            sendBuildingInventory(true);
            return;
        }
        if (session.events() != null && slot != session.player.selectedSlot()) {
            var event = new PlayerHotbarChangeEvent(session.player, session.player.selectedSlot(), slot);
            session.events().call(event);
            if (event.isCancelled()) {
                sendHotbarSelection();
                return;
            }
        }
        selectSlot(slot);
    }

    private void selectSlot(int slot) {
        if (session.playerTracker != null && slot != session.player.selectedSlot()) session.playerTracker.clearHook(session);
        session.player.selectHotbarSlot(slot);
        if (session.survival.isEating() && !session.survival.isEating(slot)) session.survival.setEating(null);
        if (session.projectiles.isDrawingBow() && !session.projectiles.isDrawingBow(slot)) session.projectiles.setDrawingBow(null);
        session.publishPlayerState();
    }

    void pickBlock(BlockPickRequestPacket request) {
        if (!session.buildingReady() || !session.canUseInventory() || hasOpenWindow()
                || request.hotbarSize() < 1 || request.hotbarSize() > BuildingHotbar.SIZE
                || !picks.take(1, System.nanoTime())) return;
        var actor = session.player;
        var world = session.currentWorld;
        var pos = request.position();
        if (!session.chunks.isWatching(pos) || !BedrockBuilding.inReach(actor, pos)) return;
        var block = world.blockState(pos.x(), pos.y(), pos.z());
        if ("minecraft:air".equals(block.identifier())) return;
        int material = ItemRegistry.materialIndex(block.identifier());
        if (material < 0 || !ItemRegistry.MATERIALS.get(material).block()) return;

        pickMaterial(material, request.hotbarSize(), request.withData());
    }

    void pickActor(com.jaiden.steorra.core.network.bedrock.packet.ClientRequests.PickActor pick) {
        if (!session.canUseInventory() || hasOpenWindow() || session.playerTracker == null
                || pick.slot() != session.player.selectedSlot() || !session.tracking.mobView.sees(pick.id())
                || !picks.take(1, System.nanoTime())) return;
        for (var mob : session.playerTracker.mobs()) {
            if (mob.runtimeId() != pick.id() || mob.world() != session.currentWorld || mob.health() <= 0) continue;
            if (!BedrockMelee.canReachMob(session.playerSnapshot(), mob)) return;
            int material = ItemRegistry.materialIndex(mob.species().identifier() + "_spawn_egg");
            if (material >= 0) pickMaterial(material, BuildingHotbar.SIZE, pick.withData());
            else sendHotbarSelection();
            return;
        }
    }

    private void pickMaterial(int material, int size, boolean withData) {
        var actor = session.player;
        var world = session.currentWorld;
        var before = actor.inventory();
        var contents = before.contents();
        if (contents.cursor().count() != 0) return;
        int mode = actor.gameMode();
        int selected = before.selectedSlot();
        var slots = contents.slots();
        if (slots.get(selected).materialIndex() == material) {
            sendHotbarSelection();
            return;
        }
        int source = -1;
        int empty = -1;
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).materialIndex() == material) {
                source = i;
                break;
            }
            if (empty < 0 && slots.get(i).count() == 0) empty = i;
        }
        if (source < 0 && mode != 1) return;
        int target = source >= 0 && source < size ? source
                : empty >= 0 && empty < size ? empty : selected;
        if (target >= size) return;
        var after = contents;
        if (source != target) {
            if (source < 0) {
                if (empty < 0 || withData) return;
                var item = new BuildingInventory.Stack(material, 1);
                if (BedrockBuilding.stack(world, item, session.blockRuntimeIds).itemId() == 0) return;
                if (empty != target) after = after.withSlot(empty, slots.get(target));
                after = after.withSlot(target, item);
            } else {
                after = after.withSlot(source, slots.get(target)).withSlot(target, slots.get(source));
            }
        }
        if (session.events() != null) {
            if (after != contents) {
                var change = new InventoryTransactionEvent(actor, contents, after);
                session.events().call(change);
                if (change.isCancelled()) {
                    sendBuildingInventory(true);
                    return;
                }
            }
            if (target != selected) {
                var change = new PlayerHotbarChangeEvent(actor, selected, target);
                session.events().call(change);
                if (change.isCancelled()) {
                    sendBuildingInventory(true);
                    return;
                }
            }
        }
        if (!session.buildingReady() || session.currentWorld != world || actor != session.player
                || !actor.commitInventory(before, mode, after, before.equipment())) return;
        selectSlot(target);
        if (after == contents) sendHotbarSelection();
        else sendBuildingInventory(true);
    }

    private List<BedrockInventory.ItemStack> catalogue = List.of();

    void sendCreativeCatalogue() {
        catalogue = List.copyOf(BedrockItems.catalogue(session.player.world(), session.blockRuntimeIds));
        session.sendPacket(com.jaiden.steorra.core.network.bedrock.packet.CreativeGroup.content(catalogue), true);
    }

    List<BedrockInventory.ItemStack> catalogue() { return catalogue; }

    void sendInventoryBootstrap() {
        sendBuildingInventory(false);
        sendArmorInventory();
        var uiSlots = new ArrayList<>(java.util.Collections.nCopies(54, BedrockInventory.ItemStack.EMPTY));
        uiSlots.set(BedrockInventory.CURSOR_SLOT, BedrockBuilding.stack(session.player.world(), session.player.activeInventory().cursor(), session.blockRuntimeIds));
        session.sendPacket(new BedrockInventory.Content(BedrockInventory.UI_WINDOW, BedrockInventory.CURSOR_CONTAINER, uiSlots), true);
        session.sendPacket(new BedrockInventory.Content(BedrockInventory.OFFHAND_WINDOW, BedrockInventory.OFFHAND_CONTAINER,
                List.of(BedrockInventory.ItemStack.EMPTY)), true);
        sendHotbarSelection();
        session.sendPacket(options, true);
    }

    void sendCatalogues() {
        sendCreativeCatalogue();
        for (byte[] batch : BedrockItems.craftingBatches(session.player.world(), session.blockRuntimeIds)) {
            if (session.transport.isClosed()) return;
            session.sendBatch(batch);
        }
    }

    void sendArmorInventory() {
        var items = new ArrayList<>(armorEquipment().items());
        items.add(BedrockInventory.ItemStack.EMPTY);
        session.sendPacket(new BedrockInventory.Content(BedrockInventory.ARMOR_WINDOW, BedrockInventory.ARMOR_CONTAINER,
                items), true);
    }

    BedrockInventory.ArmorEquipment armorEquipment() {
        var armor = session.player.survivalSlots().armor();
        return new BedrockInventory.ArmorEquipment(session.player.entityRuntimeId(), armor.stream()
                .map(stack -> BedrockBuilding.stack(session.player.world(), stack, session.blockRuntimeIds)).toList());
    }

    boolean equipmentOpen() {
        return containerKind == ContainerKind.ANVIL || containerKind == ContainerKind.ENCHANTMENT;
    }

    int craftingGridWidth() {
        if (!session.player.takesSurvivalDamage()) return 0;
        if (containerKind == ContainerKind.TABLE) return 3;
        return playerInventoryOpen ? 2 : 0;
    }

    private void sendCraftingGrid() {
        if (equipmentOpen()) {
            station.sync();
            return;
        }
        int width = craftingGridWidth();
        if (width == 0) return;
        var owned = session.player.survivalSlots();
        var grid = width == 2 ? owned.handGrid() : owned.tableGrid();
        int first = width == 2 ? BedrockInventory.HAND_GRID : BedrockInventory.TABLE_GRID;
        for (int slot = 0; slot < grid.size(); slot++) {
            session.sendPacket(new BedrockInventory.UiItem(first + slot,
                    BedrockBuilding.stack(session.currentWorld, grid.get(slot), session.blockRuntimeIds)), true);
        }
    }

    void settleWindow(int width, boolean syncClient) {
        var transaction = new SessionTransaction(session);
        var actor = transaction.player;
        var destination = transaction.storage;
        var overflow = transaction.closeWindow(width, syncClient);
        if (overflow == null) return;
        if (destination != null) {
            for (var stack : overflow) {
                destination.drop(stack, actor.x(), actor.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.15F, actor.z());
            }
        }
        if (syncClient && actor == session.player) {
            sendBuildingInventory(false);
            sendCursor(actor.activeInventory());
            session.publishPlayerState();
        }
    }

    void sendBuildingInventory(boolean select) {
        var inventory = session.player.activeInventory();
        var items = new ArrayList<BedrockInventory.ItemStack>(BedrockInventory.PLAYER_INVENTORY_SIZE);
        for (var stack : inventory.slots()) {
            items.add(BedrockBuilding.stack(session.player.world(), stack, session.blockRuntimeIds));
        }
        session.sendPacket(new BedrockInventory.Content(items), true);
        if (select) sendHotbarSelection();
    }

    private void confirmInventoryChanges(BuildingInventory before, InventoryTransaction.Result next) {
        var after = next.inventory();
        if (next.crafted() != null) {
            sendBuildingInventory(false);
            sendCursor(after);
        } else {
            int changes = 0;
            for (int i = 0; i < after.slots().size(); i++) {
                if (!after.slots().get(i).equals(before.slots().get(i))) changes++;
            }
            if (changes > 4) sendBuildingInventory(false);
            else if (changes > 0) {
                for (int i = 0; i < after.slots().size(); i++) {
                    var stack = after.slots().get(i);
                    if (!stack.equals(before.slots().get(i))) {
                        session.sendPacket(new BedrockInventory.HotbarItem(i,
                                BedrockBuilding.stack(session.currentWorld, stack, session.blockRuntimeIds)), true);
                    }
                }
            }
            if (!after.cursor().equals(before.cursor())) sendCursor(after);
        }
    }

    private void sendHotbarSelection() {
        session.sendPacket(new BedrockInventory.Selection(
                session.player.selectedSlot(), BedrockInventory.PLAYER_INVENTORY, true), true);
    }

    boolean handleInventoryChanges(BedrockInventory.Transaction transaction) {
        if (!session.canUseInventory()) return false;
        if (openContainer != null && !canUseBlockInventory(openContainer)) {
            closeBlockInventory(true);
            resyncInventory();
            return false;
        }
        if (session.survival.isEating() && !transaction.actions().isEmpty()) session.survival.setEating(null);
        if (session.projectiles.isDrawingBow() && !transaction.actions().isEmpty()) session.projectiles.setDrawingBow(null);
        if (equipmentOpen()) {
            if (station.transact(transaction)) return true;
            correctStackRequest();
            return false;
        }
        var custom = session.forms.activeScreen() instanceof PluginScreen.Chest chest ? chest.inventory() : null;
        if (custom != null && custom.readOnly()) {
            int choice = -1;
            for (var action : transaction.actions()) {
                int slot = action.slot();
                if (action.source() != BedrockInventory.Action.CONTAINER || action.container() == null
                        || action.container() != containerId || slot < 0 || slot >= custom.contents().size()) continue;
                var icon = custom.contents().get(slot);
                if (icon.count() > 0 && icon.equals(BedrockItems.resolve(session.currentWorld, action.before(), session.blockRuntimeIds))) {
                    choice = slot;
                    break;
                }
            }
            if (choice >= 0) closeBlockInventory(true, choice);
            resyncInventory();
            return false;
        }
        synchronized (custom != null ? custom : session.storage == null ? session.player : session.storage) {
            int mode = session.player.gameMode();
            var snapshot = session.player.inventory();
            var current = snapshot.contents();
            var owned = snapshot.equipment();
            var window = blockInventoryContents();
            var container = openContainer;
            int windowId = containerId;
            int gridWidth = craftingGridWidth();
            boolean catalogue = mode == 1 && container == null && transaction.actions().stream()
                    .noneMatch(action -> action.source() == BedrockInventory.Action.WORLD);
            var next = InventoryTransaction.apply(session.currentWorld, current, owned, gridWidth,
                    window.isEmpty() ? -1 : containerId, window, containerKind == ContainerKind.FURNACE,
                    catalogue, transaction.actions(), session.blockRuntimeIds);
            if (next != null && (session.storage != null || next.drops().isEmpty())
                    && allowInventoryTransaction(transaction, current, owned, next)
                    && session.buildingReady() && session.canUseInventory() && windowId == containerId && gridWidth == craftingGridWidth()
                    && java.util.Objects.equals(container, openContainer)
                    && (container == null || canUseBlockInventory(container)) && window.equals(blockInventoryContents())
                    && (containerKind == ContainerKind.ENDER_CHEST
                        ? session.player.commitEnderChest(snapshot, mode, next.inventory(), next.owned(), window, next.window())
                        : session.player.commitInventory(snapshot, mode, next.inventory(), next.owned()))) {
                for (var drop : next.drops()) session.storage.toss(drop, session.player);
                boolean windowChanged = !window.equals(next.window());
                if (windowChanged && custom != null) {
                    custom.replace(next.window());
                    session.tracking.refreshStorage();
                }
                if (windowChanged && containerKind == ContainerKind.CHEST) {
                    if (openPair == null) session.storage.setContents(openContainer, next.window());
                    else session.storage.setPairedContents(openPair, next.window());
                }
                if (windowChanged && containerKind == ContainerKind.ENDER_CHEST) session.tracking.refreshStorage();
                if (windowChanged && containerKind == ContainerKind.HOPPER) session.storage.setHopper(openContainer, next.window());
                if (windowChanged && containerKind == ContainerKind.FURNACE) {
                    int smelted = session.storage.updateFurnace(openContainer, next.window());
                    if (smelted > 0 && session.player.takesSurvivalDamage()) session.tracking.dropExperienceAtPlayer(smelted);
                }
                if (!next.owned().armor().equals(owned.armor())) {
                    sendArmorInventory();
                    session.sendPacket(armorEquipment(), true);
                }
                confirmInventoryChanges(current, next);
                if (gridWidth != 0 && (next.crafted() != null || !owned.equals(next.owned()))) sendCraftingGrid();
                session.publishPlayerState();
                return true;
            }
        }
        resyncInventory();
        return false;
    }

    void correctStackRequest() {
        inventoryCorrectionPending = true;
        flushInventoryCorrection();
    }

    void flushInventoryCorrection() {
        if (inventoryCorrectionPending && inventoryCorrections.take(1, System.nanoTime())) resyncInventory();
    }

    void resyncInventory() {
        if (!session.buildingReady()) return;
        inventoryCorrectionPending = false;
        sendBuildingInventory(false);
        sendCursor(session.player.activeInventory());
        sendArmorInventory();
        sendCraftingGrid();
        if (openContainer != null) {
            sentBlockContents = null;
            session.tracking.refreshStorage();
        }
    }

    boolean allowInventoryTransaction(BedrockInventory.Transaction transaction,
                                               BuildingInventory before, SurvivalSlots oldSlots,
                                               InventoryTransaction.Result next) {
        if (session.player.gameMode() != 1) {
            for (int slot = 0; slot < SurvivalSlots.ARMOR_SIZE; slot++) {
                var piece = oldSlots.armor().get(slot);
                if (!piece.equals(next.owned().armor().get(slot))
                        && EnchantmentRegistry.level(piece, "binding") > 0) return false;
            }
        }
        if (session.events() == null) return true;
        var after = next.inventory();
        var newSlots = next.owned();
        var drops = next.drops();
        var change = new InventoryTransactionEvent(session.player, before, after);
        session.events().call(change);
        if (change.isCancelled()) return false;
        for (int slot = 0; slot < SurvivalSlots.ARMOR_SIZE; slot++) {
            var oldArmor = oldSlots.armor().get(slot);
            var newArmor = newSlots.armor().get(slot);
            if (oldArmor.equals(newArmor)) continue;
            var event = new PlayerArmorChangeEvent(session.player, slot, oldArmor, newArmor);
            session.events().call(event);
            if (event.isCancelled()) return false;
        }
        for (var drop : drops) {
            var event = new PlayerItemDropEvent(session.player, drop);
            session.events().call(event);
            if (event.isCancelled()) return false;
        }
        var actions = transaction.actions();
        var recipe = next.crafted();
        if (recipe != null) {
            var event = new ItemCraftEvent(session.player, recipe.name(), recipe.output());
            session.events().call(event);
            if (event.isCancelled()) return false;
        }
        for (var source : actions) {
            if (source.source() != BedrockInventory.Action.CONTAINER || source.container() == null
                    || source.container() != BedrockInventory.PLAYER_INVENTORY
                    || source.before().count() <= source.after().count()) continue;
            for (var destination : actions) {
                if (destination == source || destination.source() != BedrockInventory.Action.CONTAINER
                        || destination.container() == null
                        || destination.container() != BedrockInventory.PLAYER_INVENTORY
                        || destination.after().count() <= destination.before().count()
                        || source.before().itemId() != destination.after().itemId()
                        || source.before().metadata() != destination.after().metadata()
                        || source.before().damage() != destination.after().damage()
                        || !ItemPackets.metadata(source.before()).equals(ItemPackets.metadata(destination.after()))) continue;
                var item = BedrockItems.resolve(session.currentWorld, source.before(), session.blockRuntimeIds);
                if (item != null && item.count() > 0) {
                    var event = new InventoryMoveItemEvent(session.player, source.slot(), destination.slot(),
                            item.withCount(source.before().count() - source.after().count()));
                    session.events().call(event);
                    if (event.isCancelled()) return false;
                }
                break;
            }
            break;
        }
        return true;
    }

    void sendCursor(BuildingInventory inventory) {
        session.sendPacket(new BedrockInventory.CursorItem(BedrockBuilding.stack(session.currentWorld, inventory.cursor(), session.blockRuntimeIds)), true);
    }

    void openBlockInventory(BlockPosition position, ContainerKind kind) {
        if (playerInventoryOpen || openContainer != null || !BedrockBuilding.inReach(session.player, position)
                || kind != ContainerKind.TABLE && session.storage == null) return;
        var pair = kind == ContainerKind.CHEST ? ChestPair.find(session.currentWorld, position) : null;
        if (pair != null) {
            var partner = pair.other(position);
            if (!session.building.allowInteract(partner, BlockAttachments.state(session.currentWorld, partner))) return;
        }
        if (session.events() != null) {
            var event = new InventoryOpenEvent(session.player, session.currentWorld, position, kind.name());
            session.events().call(event);
            if (event.isCancelled()) return;
        }
        session.survival.setEating(null);
        containerId = allocateWindowId();
        openContainer = position;
        openPair = pair;
        containerKind = kind;
        sentBlockContents = null;
        sentFurnace = null;
        if (kind == ContainerKind.CHEST || kind == ContainerKind.ENDER_CHEST || kind == ContainerKind.PLUGIN) {
            sendChestData(position);
            if (pair != null) sendChestData(pair.other(position));
        }
        if (kind == ContainerKind.HOPPER) session.sendPacket(new BedrockInventory.HopperData(networkPosition(position)), true);
        if (kind == ContainerKind.FURNACE) {
            session.sendPacket(new BedrockInventory.FurnaceData(networkPosition(position)), true);
            if (furnaceOptions != null) session.sendPacket(furnaceOptions, true);
        }
        session.sendPacket(new BedrockInventory.OpenPlayerInventory(networkPosition(position), containerId, kind.type), true);
        sendCursor(session.player.activeInventory());
        if (kind == ContainerKind.TABLE || equipmentOpen()) sendCraftingGrid();
        session.tracking.refreshStorage();
    }

    private int allocateWindowId() {
        lastWindowId = lastWindowId % 99 + 1;
        return lastWindowId;
    }

    void closeBlockInventory(boolean initiatedByServer) {
        closeBlockInventory(initiatedByServer, -1);
    }

    void closeBlockInventory(boolean initiatedByServer, int selection) {
        boolean custom = containerKind == ContainerKind.PLUGIN;
        if (session.events() != null) session.events().call(new InventoryCloseEvent(session.player, session.currentWorld,
                openContainer, containerKind.name()));
        session.sendPacket(new BedrockInventory.CloseContainer(containerId, containerKind.type, initiatedByServer), true);
        int width = containerKind == ContainerKind.TABLE || equipmentOpen() ? 3 : 0;
        station.reset();
        openContainer = null;
        openPair = null;
        containerKind = null;
        sentBlockContents = null;
        sentFurnace = null;
        settleWindow(width, true);
        if (custom) session.forms.finishScreen(selection);
    }

    boolean canUseBlockInventory(BlockPosition position) {
        if (!BedrockBuilding.inReach(session.player, position)) return false;
        String id = BlockAttachments.state(session.currentWorld, position).identifier();
        if (containerKind == ContainerKind.CHEST || containerKind == ContainerKind.PLUGIN)
            return BlockAttachments.CHEST.equals(id) && java.util.Objects.equals(openPair, ChestPair.find(session.currentWorld, position));
        if (containerKind == ContainerKind.ANVIL) return com.jaiden.steorra.core.gameplay.EquipmentWorkstation.isAnvil(id);
        return containerKind == ContainerKind.FURNACE ? FurnaceState.isFurnace(id) : id.equals(containerKind.block);
    }

    List<BuildingInventory.Stack> blockInventoryContents() {
        if (containerKind == ContainerKind.PLUGIN) return ((PluginScreen.Chest) session.forms.activeScreen()).inventory().contents();
        if (containerKind == ContainerKind.ENDER_CHEST) return session.player.enderChest();
        if (containerKind == ContainerKind.CHEST)
            return openPair == null ? session.storage.contents(openContainer) : session.storage.pairedContents(openPair);
        if (containerKind == ContainerKind.HOPPER) return session.storage.hopper(openContainer);
        if (containerKind == ContainerKind.FURNACE) return session.storage.furnace(openContainer).slots();
        return List.of();
    }

    enum ContainerKind {
        PLUGIN(0, BlockAttachments.CHEST),
        CHEST(0, BlockAttachments.CHEST),
        ENDER_CHEST(0, BlockAttachments.ENDER_CHEST),
        TABLE(1, CraftingRecipe.TABLE_BLOCK),
        ENCHANTMENT(3, "minecraft:enchanting_table"),
        ANVIL(5, "minecraft:anvil"),
        FURNACE(2, CraftingRecipe.FURNACE_BLOCK),
        HOPPER(8, HopperTransfers.BLOCK);
        private final int type;
        private final String block;
        ContainerKind(int type, String block) {
            this.type = type;
            this.block = block;
        }
    }

    void sendChestData(BlockPosition position) {
        String id = BlockAttachments.state(session.currentWorld, position).identifier();
        boolean ender = BlockAttachments.ENDER_CHEST.equals(id);
        if (!ender && !BlockAttachments.CHEST.equals(id)) return;
        var pair = ender ? null : ChestPair.find(session.currentWorld, position);
        session.sendPacket(new BedrockInventory.ChestData(networkPosition(position),
                pair == null ? null : networkPosition(pair.other(position)),
                pair != null && pair.first().equals(position), ender), true);
    }

    static BedrockBinary.BlockPosition networkPosition(BlockPosition position) {
        return new BedrockBinary.BlockPosition(position.x(), position.y(), position.z());
    }

    void closeActiveInventory() {
        if (session.forms.activeScreen() instanceof PluginScreen.Form) session.forms.finishScreen(-1);
        session.survival.setEating(null);
        if (openContainer != null) closeBlockInventory(true);
        if (playerInventoryOpen) {
            if (session.events() != null) session.events().call(new InventoryCloseEvent(session.player, session.currentWorld,
                    new BlockPosition((int) Math.floor(session.player.x()),
                            (int) Math.floor(session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET),
                            (int) Math.floor(session.player.z())), "PLAYER"));
            session.sendPacket(new BedrockInventory.CloseContainer(BedrockInventory.PLAYER_INVENTORY,
                    BedrockInventory.INVENTORY_WINDOW_TYPE, true), true);
            playerInventoryOpen = false;
            settleWindow(2, true);
        }
    }

    void detachWorld() {
        station.reset();
        openContainer = null;
        openPair = null;
        containerKind = null;
        playerInventoryOpen = false;
        sentBlockContents = null;
        sentFurnace = null;
    }

    void handleTransaction(BedrockInventory.Transaction transaction) {
        var release = transaction.itemRelease();
        if (release != null && release.hand() == BedrockInventory.ItemUse.MAIN_HAND
                && session.survival.isEating(release.slot())) session.survival.setEating(null);
        if (release != null) session.projectiles.releaseBow(release, System.nanoTime());
        if (session.buildingReady() && transaction.resync()) handleInventoryChanges(transaction);
        if (session.player != null) session.building.handleItemUse(transaction.itemUse(), session.player.yaw());
    }

    boolean acceptTransaction() {
        if (transactions.take(1, System.nanoTime())) return true;
        inventoryCorrectionPending = true;
        return false;
    }

    void closeInvalidContainer() {
        if (openContainer != null && !canUseBlockInventory(openContainer)) closeBlockInventory(true);
    }

    boolean hasOpenWindow() {
        return openContainer != null || playerInventoryOpen;
    }
}
