package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.BlockBreakCompleteEvent;
import com.jaiden.steorra.api.event.BlockGrowEvent;
import com.jaiden.steorra.api.event.BlockPlaceCompleteEvent;
import com.jaiden.steorra.api.event.InventoryTransactionEvent;
import com.jaiden.steorra.api.event.PlayerBlockBreakEvent;
import com.jaiden.steorra.api.event.PlayerBlockInteractEvent;
import com.jaiden.steorra.api.event.PlayerBlockPlaceEvent;
import com.jaiden.steorra.api.event.PlayerItemUseEvent;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.WorldManager;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.gameplay.Brewing;
import com.jaiden.steorra.core.gameplay.Bucket;
import com.jaiden.steorra.core.gameplay.CraftingRecipe;
import com.jaiden.steorra.core.gameplay.Crop;
import com.jaiden.steorra.core.gameplay.EquipmentWorkstation;
import com.jaiden.steorra.core.gameplay.FurnaceState;
import com.jaiden.steorra.core.gameplay.HopperTransfers;
import com.jaiden.steorra.core.gameplay.MobSpecies;
import com.jaiden.steorra.core.gameplay.PlayerBlockBreakProcessor;
import com.jaiden.steorra.core.gameplay.WheatFarming;
import com.jaiden.steorra.core.gameplay.block.MiningTool;
import com.jaiden.steorra.core.network.bedrock.BedrockPlayerMovement.Posture;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.packet.TextPacket;
import com.jaiden.steorra.core.player.BuildingHotbar;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.SurvivalSlots;
import com.jaiden.steorra.core.world.Portals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class SessionBuilding {
    private final BedrockSession session;

    final PlayerBlockBreakProcessor blockBreakProcessor = new PlayerBlockBreakProcessor(this::allowBreak);

    SessionBuilding(BedrockSession session) {
        this.session = session;
    }

    private boolean allowBreak(SteorraPlayer actor, BlockPosition position,
                               com.jaiden.steorra.api.block.BlockState state,
                               PlayerBlockBreakEvent.Cause cause) {
        if (!actor.world().rules().contains(position.x(), position.z())) return false;
        if (session.events() == null) return true;
        var event = new PlayerBlockBreakEvent(actor, actor.world(), position, state, cause);
        session.events().call(event);
        return !event.isCancelled();
    }

    private boolean allowPlace(List<PlayerBlockPlaceEvent.Edit> edits, PlayerBlockPlaceEvent.Cause cause) {
        for (var edit : edits)
            if (!session.currentWorld.rules().contains(edit.position().x(), edit.position().z())) return false;
        if (session.events() == null) return true;
        var event = new PlayerBlockPlaceEvent(session.player, session.currentWorld, edits, cause);
        session.events().call(event);
        return !event.isCancelled();
    }

    private boolean allowPlacement(BedrockBuilding.Placement placement) {
        var edits = new java.util.ArrayList<PlayerBlockPlaceEvent.Edit>();
        edits.add(new PlayerBlockPlaceEvent.Edit(placement.position(), placement.expected(),
                placement.replacement()));
        if (placement.upperReplacement() != null) {
            edits.add(new PlayerBlockPlaceEvent.Edit(BlockAttachments.above(placement.position()),
                    placement.upperExpected(), placement.upperReplacement()));
        }
        return allowPlace(edits, PlayerBlockPlaceEvent.Cause.ITEM);
    }

    private void completePlacement(List<PlayerBlockPlaceEvent.Edit> edits) {
        if (session.events() != null) session.events().call(new BlockPlaceCompleteEvent(session.player, session.currentWorld, edits));
    }

    private boolean allowPlant(BlockPosition soil, Crop crop) {
        var above = BlockAttachments.above(soil);
        if (!BlockAttachments.inside(session.currentWorld, above)) return true;
        var ground = BlockAttachments.state(session.currentWorld, soil);
        var air = BlockAttachments.state(session.currentWorld, above);
        if (!WheatFarming.canPlantOn(ground) || !air.identifier().equals("minecraft:air")) return true;
        var registry = session.currentWorld.blockStates();
        var farmland = ground.identifier().equals(WheatFarming.FARMLAND) ? ground
                : registry.type(WheatFarming.FARMLAND).defaultState();
        return allowPlace(List.of(new PlayerBlockPlaceEvent.Edit(soil, ground, farmland),
                new PlayerBlockPlaceEvent.Edit(above, air, crop.state(registry, 0))),
                PlayerBlockPlaceEvent.Cause.SEED);
    }

    private static boolean isDoorItem(int id) {
        int index = ItemRegistry.materialIndex(id);
        return index >= 0 && BlockAttachments.door(ItemRegistry.MATERIALS.get(index).identifier());
    }

    boolean allowInteract(BlockPosition position, com.jaiden.steorra.api.block.BlockState state) {
        if (session.events() == null) return true;
        var event = new PlayerBlockInteractEvent(session.player, session.currentWorld, position, state);
        session.events().call(event);
        return !event.isCancelled();
    }

    private boolean equipHeldArmor(BedrockInventory.ItemUse use) {
        if (use.hand() != BedrockInventory.ItemUse.MAIN_HAND || use.slot() != session.player.selectedSlot()
                || !session.canUseInventory() || session.inventory.hasOpenWindow()) return false;
        var snapshot = session.player.inventory();
        var held = snapshot.held();
        int slot = SurvivalSlots.armorSlot(held);
        if (slot < 0) return false;
        var item = BedrockBuilding.stack(session.currentWorld, held, session.blockRuntimeIds);
        if (!item.equals(use.item())) {
            session.inventory.resyncInventory();
            return true;
        }
        var equipped = BedrockBuilding.stack(session.currentWorld, snapshot.equipment().armor().get(slot), session.blockRuntimeIds);
        session.inventory.handleInventoryChanges(new BedrockInventory.Transaction(null, true, List.of(
                new BedrockInventory.Action(BedrockInventory.Action.CONTAINER, BedrockInventory.PLAYER_INVENTORY,
                        snapshot.selectedSlot(), item, equipped),
                new BedrockInventory.Action(BedrockInventory.Action.CONTAINER, BedrockInventory.ARMOR_WINDOW,
                        slot, equipped, item))));
        return true;
    }

    void correctItemUse(BedrockInventory.ItemUse use) {
        var block = use.clickedBlock();
        var clicked = block == null ? null : new BlockPosition(block.x(), block.y(), block.z());
        if (clicked != null && session.chunks.isWatching(clicked) && BlockAttachments.inside(session.currentWorld, clicked)) {
            session.chunks.sendAuthoritativeBlock(clicked);
            if (use.action() == BedrockInventory.ItemUse.PLACE) {
                var target = BedrockBuilding.placementTarget(session.player, use);
                if (target != null) {
                    session.chunks.sendAuthoritativeBlock(target);
                    if (isDoorItem(use.item().itemId())) {
                        var upper = BlockAttachments.above(target);
                        if (BlockAttachments.inside(session.currentWorld, upper)) session.chunks.sendAuthoritativeBlock(upper);
                    }
                }
            }
        }
    }

    void handleItemUse(BedrockInventory.ItemUse use, float yaw) {
        handleItemUse(use, yaw, session.player.pitch(), session.movement.posture == Posture.CROUCHING);
    }

    void handleItemUse(BedrockInventory.ItemUse use, float yaw, float pitch, boolean crouching) {
        if (!session.buildingReady() || use == null) return;
        var block = use.clickedBlock();
        var clicked = block == null ? null : new BlockPosition(block.x(), block.y(), block.z());
        if (session.events() != null) {
            var event = new PlayerItemUseEvent(session.player, use.item().itemId(), use.slot(),
                    use.action() == BedrockInventory.ItemUse.USE_IN_AIR ? "AIR" : "BLOCK", clicked);
            session.events().call(event);
            if (event.isCancelled()) {
                correctItemUse(use);
                session.inventory.sendBuildingInventory(false);
                return;
            }
        }
        if (use.action() == BedrockInventory.ItemUse.USE_IN_AIR) {
            if (equipHeldArmor(use) || session.projectiles.handleFishing(use, yaw, pitch) || session.projectiles.handleThrow(use, yaw, pitch)) return;
            if (use.item().itemId() == ItemRegistry.BOW_ITEM_ID) session.projectiles.startBowUse(use, System.nanoTime());
            else session.survival.handleFoodUse(use, System.nanoTime());
            return;
        }
        if (use.action() != BedrockInventory.ItemUse.PLACE || clicked == null) return;
        if (session.canUseInventory() && !crouching && BedrockBuilding.inReach(session.player, clicked)) {
            var clickedState = BlockAttachments.state(session.currentWorld, clicked);
            String identifier = clickedState.identifier();
            if (identifier.equals(Brewing.STAND) || EquipmentWorkstation.isAnvil(identifier) || identifier.equals(EquipmentWorkstation.TABLE)) {
                if (use.hand() == BedrockInventory.ItemUse.MAIN_HAND && use.slot() == session.player.selectedSlot()
                        && !session.movement.awaitingTeleport && allowInteract(clicked, clickedState)) {
                    if (identifier.equals(Brewing.STAND)) {
                        if (session.player.takesSurvivalDamage()) session.forms.openBrewing(clicked);
                    } else session.inventory.openBlockInventory(clicked, identifier.equals(EquipmentWorkstation.TABLE)
                            ? SessionInventory.ContainerKind.ENCHANTMENT : SessionInventory.ContainerKind.ANVIL);
                }
                return;
            }
            if (identifier.equals(CraftingRecipe.TABLE_BLOCK) && use.hand() == BedrockInventory.ItemUse.MAIN_HAND
                    && session.player.takesSurvivalDamage()) {
                if (!allowInteract(clicked, clickedState)) return;
                session.inventory.openBlockInventory(clicked, SessionInventory.ContainerKind.TABLE);
                return;
            }
            if (FurnaceState.isFurnace(identifier) && use.hand() == BedrockInventory.ItemUse.MAIN_HAND
                    && session.player.takesSurvivalDamage()) {
                if (!allowInteract(clicked, clickedState)) return;
                session.inventory.openBlockInventory(clicked, SessionInventory.ContainerKind.FURNACE);
                return;
            }
            if (BlockAttachments.sign(identifier)) {
                if (use.hand() != BedrockInventory.ItemUse.MAIN_HAND || use.slot() != session.player.selectedSlot()
                        || session.movement.awaitingTeleport || session.inventory.hasOpenWindow()) return;
                var before = session.player.inventory();
                boolean allowed = allowInteract(clicked, clickedState);
                if (session.player.inventory() != before) {
                    session.inventory.sendBuildingInventory(false);
                    session.publishPlayerState();
                }
                if (allowed && session.canBuild()) session.forms.openSign(clicked);
                return;
            }
            if (BlockAttachments.toggleable(identifier)) {
                if (allowInteract(clicked, clickedState)) {
                    var next = BlockAttachments.changed(session.currentWorld, clickedState,
                            Map.of("open_bit", !Boolean.TRUE.equals(clickedState.properties().get("open_bit"))));
                    var registry = session.currentWorld.blockStates();
                    if (next != null && session.currentWorld.compareAndSetBlockStateId(clicked, registry.stateId(clickedState),
                            registry.stateId(next)).isPresent()) return;
                }
                session.chunks.sendAuthoritativeBlock(clicked);
                return;
            }
            if (BlockAttachments.door(identifier)) {
                if (!allowInteract(clicked, clickedState)) {
                    var lower = BlockAttachments.upperDoor(clickedState) ? BlockAttachments.below(clicked) : clicked;
                    session.chunks.sendAuthoritativeBlock(lower);
                    var upper = BlockAttachments.above(lower);
                    if (BlockAttachments.inside(session.currentWorld, upper)) session.chunks.sendAuthoritativeBlock(upper);
                    return;
                }
                BlockAttachments.toggleDoor(session.currentWorld, clicked, clickedState);
                return;
            }
            if (session.storage != null && identifier.equals(HopperTransfers.BLOCK)) {
                if (!allowInteract(clicked, clickedState)) return;
                session.inventory.openBlockInventory(clicked, SessionInventory.ContainerKind.HOPPER);
                return;
            }
            if (session.storage != null && identifier.equals(BlockAttachments.ENDER_CHEST)) {
                if (!allowInteract(clicked, clickedState)) return;
                session.inventory.openBlockInventory(clicked, SessionInventory.ContainerKind.ENDER_CHEST);
                return;
            }
            if (session.storage != null && identifier.equals(BlockAttachments.CHEST)) {
                if (!allowInteract(clicked, clickedState)) return;
                session.inventory.openBlockInventory(clicked, SessionInventory.ContainerKind.CHEST);
                return;
            }
        }
        if (use.item().itemId() == ItemRegistry.vanillaRuntimeId(Brewing.BOTTLE)) {
            fillGlassBottle(use, clicked);
            return;
        }
        if (session.projectiles.handleFishing(use, yaw, pitch) || session.projectiles.handleThrow(use, yaw, pitch)) return;
        var bucket = Bucket.byItemId(use.item().itemId());
        if (bucket != null) {
            handleBucketUse(use, clicked, bucket);
            return;
        }
        if (use.item().itemId() == ItemRegistry.vanillaRuntimeId("minecraft:ender_eye")) {
            var server = Server.getInstance();
            if (server != null) insertEye(use, clicked, server.getWorldManager());
            return;
        }
        if (use.item().itemId() == ItemRegistry.FLINT_AND_STEEL_ITEM_ID) {
            var server = Server.getInstance();
            handleFlintAndSteel(use, clicked, server == null ? null : server.getWorldManager());
            return;
        }
        if (!session.canBuild()) return;
        if (useToolOnBlock(use, clicked)) return;
        int material = ItemRegistry.materialIndex(use.item().itemId());
        if (material >= 0 && ItemRegistry.MATERIALS.get(material).identifier().endsWith("_spawn_egg")) {
            useSpawnEgg(use, clicked, material);
            return;
        }
        var crop = material < 0 ? null : Crop.fromSeed(ItemRegistry.MATERIALS.get(material).identifier());
        if (material == ItemRegistry.materialIndex(Crop.BONE_MEAL)
                && use.hand() == BedrockInventory.ItemUse.MAIN_HAND && use.slot() == session.player.selectedSlot()
                && session.player.heldItem().materialIndex() == material && BedrockBuilding.inReach(session.player, clicked)) {
            var state = BlockAttachments.state(session.currentWorld, clicked);
            int age = Crop.age(state);
            boolean applied = false;
            var plantedCrop = Crop.fromBlock(state.identifier());
            if (plantedCrop != null && age >= 0 && age < Crop.MATURE && allowInteract(clicked, state)) {
                var grown = plantedCrop.state(session.currentWorld.blockStates(), Math.min(age + 3, Crop.MATURE));
                var event = new BlockGrowEvent(session.currentWorld, clicked, state, grown);
                if (session.events() != null) session.events().call(event);
                applied = !event.isCancelled() && session.currentWorld == session.player.world()
                        && session.player.fertilize(clicked, use.slot(), state, grown);
            }
            if (applied) session.publishPlayerState();
            else session.chunks.sendAuthoritativeBlock(clicked);
            session.inventory.sendBuildingInventory(false);
            return;
        }
        if (crop != null && use.hand() == BedrockInventory.ItemUse.MAIN_HAND
                && use.face() == 1 && session.storage != null && BuildingHotbar.validSlot(use.slot())
                && BedrockBuilding.inReach(session.player, clicked)) {
            var above = BlockAttachments.above(clicked);
            var oldSoil = BlockAttachments.state(session.currentWorld, clicked);
            var oldAbove = BlockAttachments.inside(session.currentWorld, above)
                    ? BlockAttachments.state(session.currentWorld, above) : null;
            boolean planted = allowPlant(clicked, crop) && session.player.world() == session.currentWorld
                    && session.player.plantCrop(clicked, use.slot(), crop);
            session.inventory.sendBuildingInventory(false);
            if (planted) {
                completePlacement(List.of(new PlayerBlockPlaceEvent.Edit(clicked, oldSoil,
                        BlockAttachments.state(session.currentWorld, clicked)), new PlayerBlockPlaceEvent.Edit(above,
                        oldAbove, BlockAttachments.state(session.currentWorld, above))));
                session.publishPlayerState();
            }
            else {
                session.chunks.sendAuthoritativeBlock(clicked);
                if (BlockAttachments.inside(session.currentWorld, above)) session.chunks.sendAuthoritativeBlock(above);
            }
            return;
        }
        BlockPosition target = BedrockBuilding.placementTarget(session.player, use);
        boolean placed = false;
        BedrockBuilding.Placement placement = null;
        String customId = "";
        if (target != null && use.hand() == BedrockInventory.ItemUse.MAIN_HAND && BuildingHotbar.validSlot(use.slot())) {
            var item = BedrockBuilding.stack(session.player, use.slot(), session.blockRuntimeIds);
            if (item.itemId() != 0 && item.itemId() == use.item().itemId()) {
                placement = BedrockBuilding.resolvePlacement(session.currentWorld, use, target, yaw);
                if (placement != null && !placementOverlapsPlayer(placement)
                        && allowPlacement(placement)) {
                    customId = session.player.activeInventory().slots().get(use.slot()).metadata().customId();
                    placed = session.player.placeFromHotbar(placement.position(), use.slot(), item.itemId(),
                            placement.expected(), placement.replacement(),
                            placement.upperExpected(), placement.upperReplacement());
                }
            }
        }
        if (!placed && target != null) {
            session.chunks.sendAuthoritativeBlock(target);
            if (placement != null && !target.equals(placement.position())) session.chunks.sendAuthoritativeBlock(placement.position());
            var upper = BlockAttachments.above(target);
            if (isDoorItem(use.item().itemId()) && BlockAttachments.inside(session.currentWorld, upper)) {
                session.chunks.sendAuthoritativeBlock(upper);
            }
        }
        session.inventory.sendBuildingInventory(false);
        if (placed) {
            var edits = new java.util.ArrayList<PlayerBlockPlaceEvent.Edit>();
            edits.add(new PlayerBlockPlaceEvent.Edit(placement.position(), placement.expected(), placement.replacement()));
            if (placement.upperReplacement() != null) edits.add(new PlayerBlockPlaceEvent.Edit(
                    BlockAttachments.above(placement.position()), placement.upperExpected(), placement.upperReplacement()));
            if (session.events() != null) session.events().call(new BlockPlaceCompleteEvent(session.player, session.currentWorld, edits, customId));
            if (BlockAttachments.sign(placement.replacement().identifier())) session.forms.openSign(placement.position());
            session.publishPlayerState();
        }
    }

    private boolean useToolOnBlock(BedrockInventory.ItemUse use, BlockPosition position) {
        var held = session.player.heldItem();
        if (held.count() == 0) return false;
        var tool = ItemRegistry.MATERIALS.get(held.materialIndex()).miningTool().type();
        if (tool != MiningTool.ToolType.HOE && tool != MiningTool.ToolType.AXE) return false;
        if (use.hand() != BedrockInventory.ItemUse.MAIN_HAND || use.slot() != session.player.selectedSlot()
                || !BedrockBuilding.inReach(session.player, position)
                || !BedrockBuilding.stack(session.currentWorld, held, session.blockRuntimeIds).equals(use.item())) return true;
        var state = BlockAttachments.state(session.currentWorld, position);
        var replacement = BedrockBuilding.toolReplacement(session.currentWorld, position, state, tool, use.face());
        if (replacement == null) return false;
        var edits = List.of(new PlayerBlockPlaceEvent.Edit(position, state, replacement));
        var states = session.currentWorld.blockStates();
        if (allowInteract(position, state) && allowPlace(edits, PlayerBlockPlaceEvent.Cause.ITEM)
                && session.buildingReady() && session.canBuild() && session.player.selectedSlot() == use.slot() && session.player.heldItem().equals(held)
                && session.currentWorld.compareAndSetBlockStateId(position, states.stateId(state), states.stateId(replacement)).isPresent()) {
            session.player.wearSelectedDurableItem();
            completePlacement(edits);
            session.publishPlayerState();
        }
        session.chunks.sendAuthoritativeBlock(position);
        session.sendPacket(new BedrockInventory.HotbarItem(use.slot(), BedrockBuilding.stack(session.player, use.slot(), session.blockRuntimeIds)), true);
        return true;
    }

    void insertEye(BedrockInventory.ItemUse use, BlockPosition clicked, WorldManager worlds) {
        var transaction = new SessionTransaction(session);
        var player = transaction.player;
        var world = session.currentWorld;
        if (!session.canBuild() || use.hand() != BedrockInventory.ItemUse.MAIN_HAND
                || use.slot() != player.selectedSlot() || !BedrockBuilding.inReach(player, clicked)
                || use.item().itemId() != ItemRegistry.vanillaRuntimeId("minecraft:ender_eye")) return;
        var edits = Portals.insertEye(worlds, world, clicked);
        if (edits.isEmpty()) return;
        var before = player.inventory();
        int mode = player.gameMode();
        if (BedrockBuilding.stack(player, use.slot(), session.blockRuntimeIds).itemId() != use.item().itemId()) return;
        if (!allowInteract(clicked, edits.getFirst().previousState())
                || !allowPlace(edits, PlayerBlockPlaceEvent.Cause.ITEM)) {
            session.sendPacket(TextPacket.raw("Portal activation is not allowed here."), true);
        } else if (transaction.activatePortal(before, mode, world, worlds, clicked, edits, use)) {
            completePlacement(edits);
            session.publishPlayerState();
        }
        session.chunks.sendAuthoritativeBlock(clicked);
        session.inventory.sendBuildingInventory(false);
    }

    private void useSpawnEgg(BedrockInventory.ItemUse use, BlockPosition clicked, int material) {
        var player = session.player;
        if (player.gameMode() != 1 || session.playerTracker == null || session.movement.awaitingTeleport
                || session.inventory.hasOpenWindow() || use.hand() != BedrockInventory.ItemUse.MAIN_HAND
                || use.slot() != player.selectedSlot() || player.heldItem().materialIndex() != material
                || !session.chunks.isWatching(clicked) || !BedrockBuilding.inReach(player, clicked)) return;
        var target = BedrockBuilding.placementTarget(player, use);
        if (target == null || !session.chunks.isWatching(target) || !BedrockBuilding.inReach(player, target)) return;
        var world = session.currentWorld;
        var species = MobSpecies.byName(ItemRegistry.MATERIALS.get(material).identifier().replace("_spawn_egg", ""));
        if (species == null || !allowInteract(clicked, BlockAttachments.state(world, clicked))
                || !allowInteract(target, BlockAttachments.state(world, target)) || !session.buildingReady()
                || session.currentWorld != world || player.gameMode() != 1 || player.heldItem().materialIndex() != material) return;
        session.playerTracker.summon(species, world, target.x() + 0.5F, target.y(), target.z() + 0.5F);
    }

    void handleFlintAndSteel(BedrockInventory.ItemUse use, BlockPosition clicked, WorldManager worlds) {
        if (!session.canBuild() || session.storage == null || use.hand() != BedrockInventory.ItemUse.MAIN_HAND
                || !BuildingHotbar.validSlot(use.slot()) || !BedrockBuilding.inReach(session.player, clicked)
                || session.player.selectedSlot() != use.slot()) return;
        var held = BedrockBuilding.stack(session.player, use.slot(), session.blockRuntimeIds);
        if (held.itemId() != ItemRegistry.FLINT_AND_STEEL_ITEM_ID) return;
        var state = BlockAttachments.state(session.currentWorld, clicked);
        boolean ignited = false;
        if (state.identifier().equals("minecraft:tnt")) {
            if (allowInteract(clicked, state)) ignited = session.storage.primeTnt(clicked);
        } else {
            var target = BedrockBuilding.placementTarget(session.player, use);
            if (target != null && BedrockBuilding.inReach(session.player, target)
                    && (BlockAttachments.state(session.currentWorld, target).identifier().equals("minecraft:air")
                    || BlockAttachments.state(session.currentWorld, target).identifier().equals("minecraft:fire"))) {
                if (worlds != null) {
                    var edits = Portals.ignition(worlds, session.currentWorld, target);
                    if (!edits.isEmpty()) {
                        if (allowPlace(edits, PlayerBlockPlaceEvent.Cause.ITEM)
                                && Portals.activate(worlds, session.currentWorld, target, edits)) {
                            completePlacement(edits);
                            session.player.wearSelectedDurableItem();
                            session.publishPlayerState();
                        } else {
                            session.sendPacket(TextPacket.raw("Could not activate this portal. Check build permissions and the frame."), true);
                            session.chunks.sendAuthoritativeBlock(target);
                        }
                        session.inventory.sendBuildingInventory(false);
                        return;
                    }
                }
                var before = BlockAttachments.state(session.currentWorld, target);
                if (!before.identifier().equals("minecraft:air")) return;
                var fire = session.storage.firePlacement(target);
                if (fire == null) {
                    session.chunks.sendAuthoritativeBlock(target);
                    return;
                }
                var edit = new PlayerBlockPlaceEvent.Edit(target, before, fire);
                if (allowPlace(List.of(edit), PlayerBlockPlaceEvent.Cause.ITEM)) {
                    ignited = session.currentWorld.compareAndSetBlockStateId(target,
                            session.currentWorld.blockStates().stateId(before), session.currentWorld.blockStates().stateId(fire)).isPresent();
                    if (ignited) completePlacement(List.of(edit));
                }
                if (!ignited) session.chunks.sendAuthoritativeBlock(target);
            }
        }
        if (ignited) {
            session.player.wearSelectedDurableItem();
            session.publishPlayerState();
        } else session.chunks.sendAuthoritativeBlock(clicked);
        session.inventory.sendBuildingInventory(false);
    }

    private void fillGlassBottle(BedrockInventory.ItemUse use, BlockPosition clicked) {
        if (!session.player.takesSurvivalDamage() || session.inventory.hasOpenWindow() || !session.canUseInventory()
                || use.hand() != BedrockInventory.ItemUse.MAIN_HAND || use.slot() != session.player.selectedSlot()
                || !BedrockBuilding.inReach(session.player, clicked)) return;
        var target = BedrockBuilding.bucketTarget(session.player, Bucket.EMPTY, clicked, BedrockBuilding.placementTarget(session.player, use));
        if (target == null || !BedrockBuilding.inReach(session.player, target)) return;
        var water = BlockAttachments.state(session.currentWorld, target);
        if (Bucket.source(water) != Bucket.WATER || !PlayerCollision.unobstructed(session.currentWorld, session.player.x(),
                session.player.y(), session.player.z(), target.x() + 0.5, target.y() + 0.5, target.z() + 0.5)) return;
        var inventory = session.player.inventory();
        var updated = Brewing.fillBottle(inventory);
        if (updated != null && allowInteract(target, water)) {
            var event = new InventoryTransactionEvent(session.player, inventory.contents(), updated);
            if (session.events() != null) session.events().call(event);
            if (!event.isCancelled() && session.buildingReady() && session.player.world() == session.currentWorld
                    && BedrockBuilding.inReach(session.player, target) && BlockAttachments.state(session.currentWorld, target).equals(water)
                    && session.player.commitWorkstation(inventory, updated, 0)) session.publishPlayerState();
        }
        session.inventory.sendBuildingInventory(false);
    }

    private void handleBucketUse(BedrockInventory.ItemUse use, BlockPosition clicked, Bucket bucket) {
        if (!BedrockBuilding.inReach(session.player, clicked)) return;
        var adjacent = BedrockBuilding.placementTarget(session.player, use);
        var target = BedrockBuilding.bucketTarget(session.player, bucket, clicked, adjacent);
        SteorraPlayer.BucketResult result = null;
        if (session.storage != null && session.canBuild() && session.inventory.openContainer == null && !session.inventory.playerInventoryOpen
                && use.hand() == BedrockInventory.ItemUse.MAIN_HAND && target != null
                && BedrockBuilding.inReach(session.player, target)
                && PlayerCollision.unobstructed(session.currentWorld, session.player.x(), session.player.y(), session.player.z(),
                        target.x() + 0.5, target.y() + 0.5, target.z() + 0.5)) {
            var world = session.currentWorld;
            var current = BlockAttachments.state(world, target);
            var before = session.player.inventory();
            int mode = session.player.gameMode();
            boolean evaporates = bucket.evaporates(world.settings().dimensionId());
            boolean allowed = use.slot() == before.selectedSlot() && before.held().count() > 0
                    && before.held().materialIndex() == ItemRegistry.materialIndex(bucket.item())
                    && (bucket == Bucket.EMPTY
                    ? Bucket.source(current) != null && allowBreak(session.player, target, current, PlayerBlockBreakEvent.Cause.BUCKET)
                    : bucket.canPourInto(current) && allowPlace(List.of(new PlayerBlockPlaceEvent.Edit(target,
                            current, world.blockStates().type(bucket.liquid()).defaultState())),
                            PlayerBlockPlaceEvent.Cause.BUCKET));
            if (allowed && session.currentWorld == world && session.player.world() == world && session.player.gameMode() == mode
                    && session.player.inventory() == before) result = session.player.useBucket(target, use.slot(), bucket, current);
            if (result != null && evaporates) {
                session.chunks.sendAuthoritativeBlock(target);
                session.sendPacket(TextPacket.raw("The water evaporated."), true);
            } else if (result != null && session.events() != null) {
                if (bucket == Bucket.EMPTY)
                    session.events().call(new BlockBreakCompleteEvent(session.player, session.currentWorld, target, current));
                else completePlacement(List.of(new PlayerBlockPlaceEvent.Edit(target, current,
                        BlockAttachments.state(session.currentWorld, target))));
            }
        }
        if (result != null && result.dropped().count() != 0) {
            session.storage.drop(result.dropped(), session.player.x(), session.player.y() - BedrockProtocol.PLAYER_POSITION_OFFSET + 0.15F, session.player.z());
        }
        session.inventory.sendBuildingInventory(false);
        if (result == null || !clicked.equals(target)) session.chunks.sendAuthoritativeBlock(clicked);
        if (adjacent != null && (result == null || !adjacent.equals(target))) session.chunks.sendAuthoritativeBlock(adjacent);
        if (result != null) session.publishPlayerState();
    }

    private boolean placementOverlapsPlayer(BedrockBuilding.Placement placement) {
        if (overlapsPlacement(placement, session.player.x(), session.player.y(), session.player.z(), session.movement.posture.height())) return true;
        if (session.playerTracker == null) return false;
        return session.playerTracker.snapshot().stream().anyMatch(other -> other.world() == session.currentWorld
                && other.runtimeId() != session.player.entityRuntimeId() && other.gameMode() != 6
                && overlapsPlacement(placement, other.position().x(), other.position().y(),
                other.position().z(), other.metadata().height()));
    }

    private boolean overlapsPlacement(BedrockBuilding.Placement placement, float x, float eyeY, float z, float height) {
        float feetY = eyeY - BedrockProtocol.PLAYER_POSITION_OFFSET;
        return PlayerCollision.overlapsPlacement(session.currentWorld, placement.position(), placement.replacement(),
                x, feetY, z, height) || placement.upperReplacement() != null
                && PlayerCollision.overlapsPlacement(session.currentWorld, BlockAttachments.above(placement.position()),
                placement.upperReplacement(), x, feetY, z, height);
    }
}
