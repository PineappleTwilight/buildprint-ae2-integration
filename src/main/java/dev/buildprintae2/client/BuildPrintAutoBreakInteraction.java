package dev.buildprintae2.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import com.buildprint.api.BuildprintActions;
import com.buildprint.api.BuildprintPlacements;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import dev.buildprintae2.BuildPrintAe2Config;
import dev.buildprintae2.restock.ExpectedBlockState;

/** Live Minecraft and BuildPrint adapter for printer auto-break. */
final class BuildPrintAutoBreakInteraction implements AutoBreakInteraction {
    private static final int NEARBY_SCAN_RADIUS = 6;

    @Override
    public boolean canRun() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        return BuildPrintAe2Config.clientPrinterAutoBreak()
                && BuildprintActions.isAvailable()
                && Boolean.TRUE.equals(BuildprintActions.isOn("buildprint:printer"))
                && player != null
                && player.isAlive()
                && minecraft.level != null
                && minecraft.gameMode != null
                && minecraft.gameMode.getPlayerMode() == GameType.SURVIVAL
                && minecraft.getConnection() != null
                && minecraft.screen == null
                && !minecraft.options.keyAttack.isDown();
    }

    @Override
    public List<AutoBreakTarget> candidates() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return List.of();
        }
        BlockPos playerPosition = minecraft.player.blockPosition();
        String dimension = minecraft.level.dimension().location().toString();
        List<BuildPrintPlacementReader.Placement> placements = BuildPrintPlacementReader.readInside(
                playerPosition, dimension);
        return BuildPrintPlacementReader.nearbyAutoBreakTargets(
                placements, playerPosition, NEARBY_SCAN_RADIUS);
    }

    @Override
    public Optional<PreparedAutoBreakTarget> prepare(AutoBreakTarget target, int preferredToolSlot) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || target == null
                || !BuildprintPlacements.exists(target.placementId())
                || !BuildprintPlacements.visible(target.placementId())
                || BuildprintPlacements.version(target.placementId()) != target.placementVersion()
                || !BuildPrintPlacementReader.sameDimension(
                        BuildprintPlacements.dimension(target.placementId()),
                        minecraft.level.dimension().location().toString())) {
            return Optional.empty();
        }

        BlockPos position = target.position();
        if (!minecraft.level.hasChunkAt(position)
                || !AutoBreakTargetSafety.isMismatchStatus(BuildprintPlacements.statusIn(
                        target.placementId(), position.getX(), position.getY(), position.getZ()))) {
            return Optional.empty();
        }

        Optional<BlockState> currentExpected = ExpectedBlockState.parse(BuildprintPlacements.expectedIn(
                target.placementId(), position.getX(), position.getY(), position.getZ()));
        if (currentExpected.isEmpty() || !currentExpected.get().equals(target.expectedState())) {
            return Optional.empty();
        }

        BlockState actual = minecraft.level.getBlockState(position);
        if (!AutoBreakTargetSafety.isSafeBlock(actual, target.expectedState(), minecraft.level,
                position, minecraft.level.getBlockEntity(position) != null)
                || !hasConsensus(target, actual, minecraft.level.dimension().location().toString())) {
            return Optional.empty();
        }

        Optional<Direction> face = AutoBreakReach.visibleFace(player, minecraft.level, position);
        if (face.isEmpty()) {
            return Optional.empty();
        }

        OptionalInt toolSlot = HotbarToolSelector.isSuitable(
                player.getInventory(), actual, preferredToolSlot)
                        ? OptionalInt.of(preferredToolSlot)
                        : HotbarToolSelector.select(player.getInventory(), actual);
        if (toolSlot.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PreparedAutoBreakTarget(
                target, actual, face.get(), toolSlot.getAsInt()));
    }

    static boolean hasConsensus(AutoBreakTarget target, BlockState actual, String dimension) {
        BlockPos position = target.position();
        int[] covering = BuildprintPlacements.placementsAt(
                dimension, position.getX(), position.getY(), position.getZ());
        if (covering == null) {
            return false;
        }

        List<BlockState> expectations = new ArrayList<>(covering.length);
        for (int id : covering) {
            if (!BuildprintPlacements.visible(id)) {
                continue;
            }
            String expected = BuildprintPlacements.expectedIn(
                    id, position.getX(), position.getY(), position.getZ());
            expectations.add(ExpectedBlockState.parse(expected).orElse(null));
        }
        return AutoBreakOverlap.allowsReplacement(expectations, actual, target.expectedState());
    }

    @Override
    public BlockState currentState(BlockPos position) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null
                ? Blocks.AIR.defaultBlockState()
                : minecraft.level.getBlockState(position);
    }

    @Override
    public int selectedSlot() {
        return Minecraft.getInstance().player.getInventory().selected;
    }

    @Override
    public void selectSlot(int slot) {
        Minecraft.getInstance().player.getInventory().selected = slot;
    }

    @Override
    public MineResult mine(PreparedAutoBreakTarget target) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || minecraft.gameMode == null) {
            return MineResult.REJECTED;
        }

        BlockPos position = target.target().position();
        BlockState current = minecraft.level.getBlockState(position);
        if (current.requiresCorrectToolForDrops()
                && !player.hasCorrectToolForDrops(current, minecraft.level, position)) {
            return MineResult.REJECTED;
        }

        boolean accepted = minecraft.gameMode.continueDestroyBlock(position, target.face());
        BlockState after = minecraft.level.getBlockState(position);
        if (after.isAir() || after.equals(target.target().expectedState())) {
            return MineResult.BROKEN;
        }
        return accepted ? MineResult.IN_PROGRESS : MineResult.REJECTED;
    }

    @Override
    public void stopMining() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode != null) {
            minecraft.gameMode.stopDestroyBlock();
        }
    }
}
