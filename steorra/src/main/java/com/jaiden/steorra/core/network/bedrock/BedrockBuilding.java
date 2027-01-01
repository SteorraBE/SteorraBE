package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.core.gameplay.SplashPotion;
import com.jaiden.steorra.core.gameplay.Brewing;
import com.jaiden.steorra.core.gameplay.block.MiningTool.ToolType;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.core.gameplay.BlockAttachments;
import com.jaiden.steorra.core.gameplay.BlockConnections;
import com.jaiden.steorra.core.gameplay.ChestPair;
import com.jaiden.steorra.core.gameplay.HopperTransfers;
import com.jaiden.steorra.core.gameplay.Bucket;
import com.jaiden.steorra.core.gameplay.FluidFlow;
import com.jaiden.steorra.core.network.bedrock.packet.BedrockInventory;
import com.jaiden.steorra.core.network.bedrock.registry.BedrockBlockRuntimeRegistry;
import com.jaiden.steorra.core.player.ItemRegistry;
import com.jaiden.steorra.core.player.BuildingInventory;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.api.item.NativeItemRegistry;

import java.util.HashMap;
import java.util.Map;

final class BedrockBuilding {
    private static final String HALF = "minecraft:vertical_half";
    private BedrockBuilding() {}

    static BedrockInventory.ItemStack stack(SteorraPlayer player, int slot, BedrockBlockRuntimeRegistry runtimeIds) {
        return stack(player.world(), player.activeInventory().slots().get(slot), runtimeIds);
    }

    static BedrockInventory.ItemStack stack(World world, BuildingInventory.Stack stack,
                                            BedrockBlockRuntimeRegistry runtimeIds) {
        if (stack.count() == 0 || runtimeIds == null) return BedrockInventory.ItemStack.EMPTY;
        var material = ItemRegistry.MATERIALS.get(stack.materialIndex());
        if (!stack.metadata().customId().isEmpty()) {
            var nativeItem = NativeItemRegistry.global().find(stack.metadata().customId());
            if (nativeItem != null && nativeItem.baseMaterialIndex() == stack.materialIndex())
                return ItemPackets.stack(nativeItem.runtimeId(), stack.count(), 0, 0,
                        stack.damage(), stack.metadata());
        }
        if (material.itemId() == ItemRegistry.POTION_ID) {
            int id = Brewing.variant(stack.metadata());
            if (id < 0) return BedrockInventory.ItemStack.EMPTY;
            return ItemPackets.stack(material.itemId(), 1, id, 0, 0, stack.metadata());
        }
        if (material.itemId() == ItemRegistry.SPLASH_POTION_ID) {
            var potion = SplashPotion.from(stack.metadata());
            if (potion == null) return BedrockInventory.ItemStack.EMPTY;
            return ItemPackets.stack(material.itemId(), 1, potion.variant, 0, 0, stack.metadata());
        }
        if (!material.block()) {
            return ItemPackets.stack(material.itemId(), stack.count(), 0, 0,
                    stack.damage(), stack.metadata());
        }
        var block = world.blockStates().findType(material.identifier());
        if (block.isEmpty() || !runtimeIds.contains(block.get().defaultState())) return BedrockInventory.ItemStack.EMPTY;
        return ItemPackets.stack(material.itemId(), stack.count(), 0,
                runtimeIds.runtimeId(block.get().defaultState()), stack.damage(), stack.metadata());
    }

    static BlockPosition placementTarget(SteorraPlayer player, BedrockInventory.ItemUse use) {
        if (use.action() != BedrockInventory.ItemUse.PLACE) return null;
        var clicked = use.clickedBlock();
        if (!inReach(player, new BlockPosition(clicked.x(), clicked.y(), clicked.z()))) return null;
        var target = switch (use.face()) {
            case 0 -> new BlockPosition(clicked.x(), clicked.y() - 1, clicked.z());
            case 1 -> new BlockPosition(clicked.x(), clicked.y() + 1, clicked.z());
            case 2 -> new BlockPosition(clicked.x(), clicked.y(), clicked.z() - 1);
            case 3 -> new BlockPosition(clicked.x(), clicked.y(), clicked.z() + 1);
            case 4 -> new BlockPosition(clicked.x() - 1, clicked.y(), clicked.z());
            case 5 -> new BlockPosition(clicked.x() + 1, clicked.y(), clicked.z());
            default -> null;
        };
        return target != null && insideHeight(player.world(), target.y())
                && PlayerCollision.insideHorizontalBounds(target.x(), target.z()) ? target : null;
    }

    static boolean inReach(SteorraPlayer player, BlockPosition clicked) {
        if (!player.world().rules().contains(clicked.x(), clicked.z())) return false;
        double dx = clicked.x() + 0.5 - player.x();
        double dy = clicked.y() + 0.5 - player.y();
        double dz = clicked.z() + 0.5 - player.z();
        int reach = player.gameMode() == 1 ? 7 : 6;
        return dx * dx + dy * dy + dz * dz <= reach * reach && insideHeight(player.world(), clicked.y());
    }

    static BlockPosition bucketTarget(SteorraPlayer player, Bucket bucket, BlockPosition clicked,
                                      BlockPosition adjacent) {
        var block = BlockAttachments.state(player.world(), clicked);
        if (bucket == Bucket.EMPTY) {
            if (Bucket.source(block) != null) return clicked;
            if (FluidFlow.canReplace(block) || adjacent == null) return null;
            return Bucket.source(BlockAttachments.state(player.world(), adjacent)) != null ? adjacent : null;
        }
        if (FluidFlow.isFluid(block) && bucket.canPourInto(block)) return clicked;
        return block.identifier().equals("minecraft:air") ? null : adjacent;
    }

    static Placement resolvePlacement(World world, BedrockInventory.ItemUse use, BlockPosition adjacent, float yaw) {
        int index = ItemRegistry.materialIndex(use.item().itemId());
        if (index < 0) return null;
        var material = ItemRegistry.MATERIALS.get(index);
        boolean sign = material.identifier().endsWith("_sign");
        if (!material.block() && !sign) return null;
        var type = world.blockStates().findType(sign
                ? BlockAttachments.signBlock(material.identifier(), use.face() != 1) : material.identifier());
        if (type.isEmpty()) return null;
        BlockState state = type.get().defaultState();
        var clicked = use.clickedBlock();
        BlockState support = world.blockState(clicked.x(), clicked.y(), clicked.z());
        if (FluidFlow.canReplace(support)) return null;
        BlockState occupied = world.blockState(adjacent.x(), adjacent.y(), adjacent.z());

        if (sign) {
            if (use.face() < 1 || use.face() > 5 || !PlayerCollision.supportsAttachment(support, use.face() == 1)) return null;
            state = withProperties(world, state, use.face() == 1
                    ? Map.of("ground_sign_direction", Math.floorMod(Math.round(yaw / 22.5F) + 8, 16))
                    : Map.of("facing_direction", use.face()));
        } else if (material.identifier().equals("minecraft:end_portal_frame")) {
            state = withProperties(world, state, Map.of("minecraft:cardinal_direction", facing(yaw + 180),
                    "end_portal_eye_bit", false));
        } else if (material.identifier().endsWith("fence_gate")) {
            state = withProperties(world, state, Map.of("minecraft:cardinal_direction", facing(yaw)));
        } else if (material.identifier().endsWith("trapdoor")) {
            int direction = switch (use.face()) {
                case 2 -> 3;
                case 3 -> 2;
                case 4 -> 1;
                case 5 -> 0;
                default -> switch (facing(yaw)) {
                    case "west" -> 1;
                    case "south" -> 2;
                    case "north" -> 3;
                    default -> 0;
                };
            };
            state = withProperties(world, state, Map.of("direction", direction, "upside_down_bit", upperHalf(use)));
        } else if (material.identifier().equals(HopperTransfers.BLOCK)) {
            int outlet = switch (use.face()) {
                case 2, 3, 4, 5 -> use.face() ^ 1;
                default -> 0;
            };
            state = withProperties(world, state, Map.of("facing_direction", outlet, "toggle_bit", false));
        } else if (BlockAttachments.door(material.identifier())) {
            var upper = BlockAttachments.above(adjacent);
            var below = BlockAttachments.below(adjacent);
            if (!BlockAttachments.inside(world, upper) || !BlockAttachments.inside(world, below)
                    || !PlayerCollision.supportsAttachment(BlockAttachments.state(world, below), true)) return null;
            var upperExpected = BlockAttachments.state(world, upper);
            if (!occupied.identifier().equals("minecraft:air") || !upperExpected.identifier().equals("minecraft:air")) return null;
            var lowerState = withProperties(world, state, Map.of("minecraft:cardinal_direction", facing(yaw)));
            if (lowerState == null) return null;
            var upperState = withProperties(world, lowerState, Map.of("upper_block_bit", true));
            return upperState == null ? null : new Placement(adjacent, occupied, lowerState, upperExpected, upperState);
        } else if (material.identifier().equals(BlockAttachments.TORCH)) {
            if (use.face() == 0 || !PlayerCollision.supportsAttachment(support, use.face() == 1)) return null;
            String direction = switch (use.face()) {
                case 2 -> "north";
                case 3 -> "south";
                case 4 -> "west";
                case 5 -> "east";
                default -> "top";
            };
            state = withProperties(world, state, Map.of("torch_facing_direction", direction));
        } else if (material.identifier().equals(BlockAttachments.CHEST)
                || material.identifier().equals(BlockAttachments.ENDER_CHEST)) {
            state = withProperties(world, state, Map.of("minecraft:cardinal_direction", facing(yaw + 180)));
            if (state == null || material.identifier().equals(BlockAttachments.CHEST)
                    && !ChestPair.canPlace(world, adjacent, state)) return null;
        } else if (material.identifier().equals("minecraft:carved_pumpkin")
                || material.identifier().equals("minecraft:lit_pumpkin")) {
            state = withProperties(world, state, Map.of("minecraft:cardinal_direction", facing(yaw + 180)));
        } else if (material.identifier().endsWith("_slab")) {
            if (support.identifier().equals(material.identifier())) {
                boolean topSlab = "top".equals(support.properties().get(HALF));
                if ((use.face() == 1 && !topSlab) || (use.face() == 0 && topSlab)) {
                    return doubleSlab(world, new BlockPosition(clicked.x(), clicked.y(), clicked.z()), support);
                }
            }
            if (occupied.identifier().equals(material.identifier())) return doubleSlab(world, adjacent, occupied);
            state = withProperties(world, state, Map.of(HALF, upperHalf(use) ? "top" : "bottom"));
        } else if (material.identifier().endsWith("_stairs")) {
            int quadrant = Math.floorMod((int) Math.floor((yaw % 360F + 45) / 90F), 4);
            int direction = switch (quadrant) {
                case 0 -> 2;
                case 1 -> 1;
                case 2 -> 3;
                default -> 0;
            };
            state = withProperties(world, state, Map.of("upside_down_bit", upperHalf(use),
                    "weirdo_direction", direction));
        } else if (state.properties().containsKey("pillar_axis")) {
            String axis = switch (use.face()) {
                case 2, 3 -> "z";
                case 4, 5 -> "x";
                default -> "y";
            };
            state = withProperties(world, state, Map.of("pillar_axis", axis));
        }
        return state != null && FluidFlow.canReplace(occupied)
                ? new Placement(adjacent, occupied, BlockConnections.shape(world, adjacent, state)) : null;
    }

    private static String facing(float yaw) {
        return switch (Math.floorMod((int) Math.floor((yaw % 360F + 45) / 90F), 4)) {
            case 0 -> "south";
            case 1 -> "west";
            case 2 -> "north";
            default -> "east";
        };
    }

    private static boolean upperHalf(BedrockInventory.ItemUse use) {
        return use.face() == 0 || (use.face() >= 2 && Float.isFinite(use.hitY()) && use.hitY() > 0.5F);
    }

    private static Placement doubleSlab(World world, BlockPosition target, BlockState single) {
        var type = world.blockStates().findType(ItemRegistry.doubleSlab(single.identifier()));
        if (type.isEmpty()) return null;
        var state = withProperties(world, type.get().defaultState(),
                Map.of(HALF, "top".equals(single.properties().get(HALF)) ? "top" : "bottom"));
        return state == null ? null : new Placement(target, single, state);
    }

    static BlockState toolReplacement(World world, BlockPosition position, BlockState state,
                                      ToolType tool, int face) {
        String name = state.identifier();
        if (tool == ToolType.HOE) {
            if (face <= 0 || face > 5 || !(name.equals("minecraft:dirt") || name.equals("minecraft:grass_block")
                    || name.equals("minecraft:coarse_dirt") || name.equals("minecraft:dirt_path"))) return null;
            var above = BlockAttachments.above(position);
            if (!BlockAttachments.inside(world, above) || !BlockAttachments.state(world, above).identifier().equals("minecraft:air"))
                return null;
            return world.blockStates().type(name.equals("minecraft:coarse_dirt") ? "minecraft:dirt" : "minecraft:farmland")
                    .defaultState();
        }
        if (tool != ToolType.AXE
                || !name.startsWith("minecraft:") || name.startsWith("minecraft:stripped_")
                || !(name.endsWith("_log") || name.endsWith("_wood") || name.endsWith("_hyphae")
                || name.equals("minecraft:crimson_stem") || name.equals("minecraft:warped_stem")
                || name.equals("minecraft:bamboo_block"))) return null;
        var type = world.blockStates().findType("minecraft:stripped_" + name.substring(10));
        if (type.isEmpty()) return null;
        var stripped = type.get().defaultState();
        var axis = state.properties().get("pillar_axis");
        return axis != null && stripped.properties().containsKey("pillar_axis")
                ? withProperties(world, stripped, Map.of("pillar_axis", axis)) : stripped;
    }

    private static BlockState withProperties(World world, BlockState state, Map<String, ?> overrides) {
        var values = new HashMap<>(state.properties());
        values.putAll(overrides);
        return world.blockStates().findState(state.identifier(), values).orElse(null);
    }

    record Placement(BlockPosition position, BlockState expected, BlockState replacement,
                     BlockState upperExpected, BlockState upperReplacement) {
        Placement(BlockPosition position, BlockState expected, BlockState replacement) {
            this(position, expected, replacement, null, null);
        }
    }

    private static boolean insideHeight(World world, int y) {
        return y >= world.settings().minY() && y <= world.settings().maxY();
    }
}
