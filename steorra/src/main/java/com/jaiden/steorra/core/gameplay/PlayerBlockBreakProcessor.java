package com.jaiden.steorra.core.gameplay;

import com.jaiden.steorra.api.block.BlockState;
import com.jaiden.steorra.api.event.PlayerBlockBreakEvent;
import com.jaiden.steorra.api.world.BlockBreakProgress;
import com.jaiden.steorra.api.world.BlockChange;
import com.jaiden.steorra.api.world.BlockPosition;
import com.jaiden.steorra.api.world.World;
import com.jaiden.steorra.core.gameplay.block.BlockBreakProfile;
import com.jaiden.steorra.core.gameplay.block.MiningTool;
import com.jaiden.steorra.core.gameplay.block.VanillaBlockBreakRegistry;
import com.jaiden.steorra.core.network.bedrock.BedrockBinary;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerActionType;
import com.jaiden.steorra.core.network.bedrock.packet.PlayerAuthInputPacket;
import com.jaiden.steorra.core.player.PlayerCollision;
import com.jaiden.steorra.core.player.SteorraPlayer;
import com.jaiden.steorra.core.player.BuildingInventory.Stack;
import com.jaiden.steorra.api.item.EnchantmentRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class PlayerBlockBreakProcessor {
    private static final double MAX_BREAK_DISTANCE_SQUARED = 64.0;
    private static final HandleResult NO_ACTIONS = new HandleResult(List.of(), List.of());

    private BlockPosition activeTarget;
    private int activeStateId = -1;
    private long lastProgressInputTick;
    private int ticksToBreak;
    private double progress;
    private MiningTool miningTool = MiningTool.HAND;
    private Stack miningStack = Stack.EMPTY;
    private final BeforeBreak beforeBreak;

    @FunctionalInterface
    public interface BeforeBreak {
        boolean allow(SteorraPlayer player, BlockPosition position, BlockState state,
                      PlayerBlockBreakEvent.Cause cause);
    }

    public PlayerBlockBreakProcessor() {
        this((player, position, state, cause) -> true);
    }

    public PlayerBlockBreakProcessor(BeforeBreak beforeBreak) {
        this.beforeBreak = Objects.requireNonNull(beforeBreak, "beforeBreak");
    }

    public HandleResult handle(SteorraPlayer player, PlayerAuthInputPacket input) {
        World world = player.world();
        Objects.requireNonNull(input, "input");
        if (activeTarget == null && input.blockActions().isEmpty()) return NO_ACTIONS;
        ArrayList<BlockPosition> corrections = new ArrayList<>();
        ArrayList<MinedBlock> broken = new ArrayList<>();

        advance(world, player, input.inputTick(), broken, corrections);

        for (PlayerAuthInputPacket.BlockAction action : input.blockActions()) {
            PlayerActionType actionType = PlayerActionType.fromWireValue(action.action());
            BlockPosition position = toWorldPosition(action.blockPosition());
            switch (actionType) {
                case START_DESTROY_BLOCK -> begin(world, player, input.inputTick(), position);
                case CONTINUE_DESTROY_BLOCK, CRACK_BLOCK -> {
                    if (activeTarget == null || !activeTarget.equals(position)) {
                        begin(world, player, input.inputTick(), position);
                    }
                }
                case PREDICT_DESTROY_BLOCK -> {
                    if (activeTarget != null && activeTarget.equals(position)) {
                        double firstTick = miningSpeed(player, VanillaBlockBreakRegistry.profile(
                                world.blockStates().state(activeStateId)).progressPerTick(miningTool));
                        if (progress + firstTick >= BlockBreakProfile.COMPLETE_PROGRESS) {
                            complete(world, player, broken, corrections);
                        } else {
                            corrections.add(position);
                        }
                    } else if (isWithinWorld(world, position)) {
                        BlockState state = world.blockState(position.x(), position.y(), position.z());
                        if (!"minecraft:air".equals(state.identifier())) corrections.add(position);
                    }
                }
                case ABORT_DESTROY_BLOCK -> {
                    if (activeTarget == null || activeTarget.equals(position)) stop(world);
                }
                case STOP_DESTROY_BLOCK -> stop(world);
                default -> {
                }
            }
        }

        advance(world, player, input.inputTick(), broken, corrections);
        return new HandleResult(corrections, broken);
    }

    public Optional<BlockChange> handleCreativeDestroy(World world,
                                                        float playerX,
                                                        float playerY,
                                                        float playerZ,
                                                        BedrockBinary.BlockPosition networkPosition) {
        BlockPosition position = toWorldPosition(networkPosition);
        if (!isWithinWorld(world, position)
                || !isWithinReach(playerX, playerY, playerZ, position)) {
            return Optional.empty();
        }
        int stateId = world.blockStateId(position.x(), position.y(), position.z());
        BlockState state = world.blockStates().state(stateId);
        if (!VanillaBlockBreakRegistry.profile(state).breakable()
                || "minecraft:air".equals(state.identifier())) {
            return Optional.empty();
        }
        return breakTarget(world, position, stateId);
    }

    public Optional<BlockChange> handleCreativeDestroy(SteorraPlayer player,
                                                        BedrockBinary.BlockPosition networkPosition) {
        World world = player.world();
        BlockPosition position = toWorldPosition(networkPosition);
        if (!isValidTarget(world, player, position)) return Optional.empty();
        int stateId = world.blockStateId(position.x(), position.y(), position.z());
        BlockState state = world.blockStates().state(stateId);
        if (!VanillaBlockBreakRegistry.profile(state).breakable()
                || "minecraft:air".equals(state.identifier())
                || !beforeBreak.allow(player, position, state, PlayerBlockBreakEvent.Cause.CREATIVE)) {
            return Optional.empty();
        }
        return breakTarget(world, position, stateId);
    }

    public void setMiningTool(World world, MiningTool tool) {
        setMiningTool(world, tool, Stack.EMPTY);
    }

    public void setMiningTool(World world, MiningTool tool, Stack stack) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(tool, "tool");
        Objects.requireNonNull(stack, "stack");
        if (tool.equals(miningTool) && stack.equals(miningStack)) return;
        stop(world);
        miningTool = tool;
        miningStack = stack;
    }

    public MiningTool miningTool() {
        return miningTool;
    }

    public void reset(World world) {
        Objects.requireNonNull(world, "world");
        stop(world);
    }

    public void reset() {
        clearState();
    }

    public BlockPosition activeTarget() {
        return activeTarget;
    }

    public int ticksToBreak() {
        return ticksToBreak;
    }

    private void begin(World world, SteorraPlayer player, long inputTick, BlockPosition position) {
        if (!isValidTarget(world, player, position)) {
            stop(world);
            return;
        }

        int stateId = world.blockStateId(position.x(), position.y(), position.z());
        BlockState state = world.blockStates().state(stateId);
        BlockBreakProfile profile = VanillaBlockBreakRegistry.profile(state);
        if ("minecraft:air".equals(state.identifier()) || !profile.breakable()) {
            stop(world);
            return;
        }

        if (position.equals(activeTarget) && stateId == activeStateId) return;
        stop(world);

        int requiredTicks = breakTicks(miningSpeed(player, profile.progressPerTick(miningTool)));
        if (requiredTicks == Integer.MAX_VALUE) return;

        activeTarget = position;
        activeStateId = stateId;
        lastProgressInputTick = inputTick;
        ticksToBreak = requiredTicks;
        progress = 0.0D;
        world.publishBlockBreakProgress(position, BlockBreakProgress.Phase.START, ticksToBreak);
    }

    private void advance(World world, SteorraPlayer player, long inputTick, List<MinedBlock> broken,
                         List<BlockPosition> corrections) {
        if (activeTarget == null) return;
        if (!isValidTarget(world, player, activeTarget)
                || world.blockStateId(activeTarget.x(), activeTarget.y(), activeTarget.z()) != activeStateId) {
            stop(world);
            return;
        }
        if (Long.compareUnsigned(inputTick, lastProgressInputTick) > 0) {
            long elapsed = inputTick - lastProgressInputTick;
            BlockState state = world.blockStates().state(activeStateId);
            double perTick = miningSpeed(player, VanillaBlockBreakRegistry.profile(state).progressPerTick(miningTool));
            progress += unsignedElapsedAsDouble(elapsed) * perTick;
            lastProgressInputTick = inputTick;
            int duration = breakTicks(perTick);
            if (duration != ticksToBreak && !ready()) {
                ticksToBreak = duration;
                world.publishBlockBreakProgress(activeTarget, BlockBreakProgress.Phase.SPEED, duration);
            }
        }
        if (ready()) complete(world, player, broken, corrections);
    }

    private boolean ready() {
        return activeTarget != null && progress >= BlockBreakProfile.COMPLETE_PROGRESS;
    }

    private static int breakTicks(double progress) {
        if (!(progress > 0)) return Integer.MAX_VALUE;
        return Math.max(1, (int) Math.ceil(BlockBreakProfile.COMPLETE_PROGRESS / progress));
    }

    private double miningSpeed(SteorraPlayer player, double base) {
        if (PlayerCollision.submergedWithoutAir(
                player.world(), player.x(), player.y(), player.z())
                && EnchantmentRegistry.level(player.survivalSlots().armor().getFirst(), "aqua_affinity") == 0)
            base *= 0.2;
        double speed = miningStack.count() == 0 ? base : EnchantmentRegistry.global().miningSpeed(miningStack, base);
        return speed * (1.0 + 0.2 * player.temporaryEffects().level(com.jaiden.steorra.api.player.TemporaryEffects.Type.HASTE));
    }

    private static double unsignedElapsedAsDouble(long value) {
        if (value >= 0L) return value;
        return (double) (value & Long.MAX_VALUE) + 0x1.0p63;
    }

    private void complete(World world, SteorraPlayer player, List<MinedBlock> broken,
                          List<BlockPosition> corrections) {
        BlockPosition target = activeTarget;
        int expectedStateId = activeStateId;
        if (target == null) return;
        stop(world);
        BlockState state = world.blockStates().state(expectedStateId);
        if (!beforeBreak.allow(player, target, state, PlayerBlockBreakEvent.Cause.MINING)) {
            corrections.add(target);
            return;
        }
        Optional<BlockChange> change = breakTarget(world, target, expectedStateId);
        if (change.isEmpty()) {
            int currentStateId = world.blockStateId(target.x(), target.y(), target.z());
            if (!"minecraft:air".equals(world.blockStates().state(currentStateId).identifier()))
                corrections.add(target);
            return;
        }
        BlockChange removed = change.orElseThrow();
        BlockBreakProfile profile = VanillaBlockBreakRegistry.profile(removed.oldState());
        boolean harvested = profile.canHarvest(miningTool);
        if (profile.hardness() > 0 && miningTool != MiningTool.HAND && player.wearSelectedTool()) {
            miningTool = MiningTool.HAND;
        }
        broken.add(new MinedBlock(removed, harvested));
    }

    private void stop(World world) {
        if (activeTarget != null) {
            world.publishBlockBreakProgress(activeTarget, BlockBreakProgress.Phase.STOP, 0);
        }
        clearState();
    }

    private void clearState() {
        activeTarget = null;
        activeStateId = -1;
        lastProgressInputTick = 0L;
        ticksToBreak = 0;
        progress = 0.0D;
    }

    private static Optional<BlockChange> breakTarget(World world, BlockPosition position, int expectedStateId) {
        int airStateId = world.blockStates().stateId(world.blockStates().type("minecraft:air").defaultState());
        return world.compareAndSetBlockStateId(position, expectedStateId, airStateId);
    }

    private static boolean isValidTarget(World world, SteorraPlayer player, BlockPosition position) {
        return isWithinWorld(world, position)
                && isWithinReach(player.x(), player.y(), player.z(), position);
    }

    private static boolean isWithinWorld(World world, BlockPosition position) {
        return position.y() >= world.settings().minY() && position.y() <= world.settings().maxY();
    }

    private static boolean isWithinReach(float playerX, float playerY, float playerZ, BlockPosition block) {
        double dx = (block.x() + 0.5) - playerX;
        double dy = (block.y() + 0.5) - playerY;
        double dz = (block.z() + 0.5) - playerZ;
        return dx * dx + dy * dy + dz * dz <= MAX_BREAK_DISTANCE_SQUARED;
    }

    private static BlockPosition toWorldPosition(BedrockBinary.BlockPosition position) {
        return new BlockPosition(position.x(), position.y(), position.z());
    }

    public record MinedBlock(BlockChange change, boolean harvested) {}

    public record HandleResult(List<BlockPosition> corrections, List<MinedBlock> broken) {
        public HandleResult {
            corrections = List.copyOf(Objects.requireNonNull(corrections, "corrections"));
            broken = List.copyOf(broken);
        }
    }
}
