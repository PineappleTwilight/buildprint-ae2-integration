package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AutoBreakReachTest {
    private static final BlockPos TARGET = new BlockPos(1, 1, 1);
    private static final Vec3 EYES = new Vec3(0.0, 2.0, 0.0);

    @Test
    void returnsTheVisibleTargetFace() {
        Player player = player(true);
        Level level = level(hit(TARGET));
        when(level.getWorldBorder()).thenReturn(new WorldBorder());

        Optional<Direction> face = AutoBreakReach.visibleFace(player, level, TARGET);

        assertThat(face).contains(Direction.NORTH);
        ArgumentCaptor<ClipContext> context = ArgumentCaptor.forClass(ClipContext.class);
        verify(level).clip(context.capture());
        BlockState soulSand = Blocks.SOUL_SAND.defaultBlockState();
        assertThat(context.getValue().getBlockShape(soulSand, level, TARGET))
                .isEqualTo(soulSand.getShape(level, TARGET, CollisionContext.of(player)));
    }

    @Test
    void rejectsOutOfRangeOccludedAndOutsideBorderTargets() {
        Player outOfRange = player(false);
        Level level = level(hit(TARGET));
        when(level.getWorldBorder()).thenReturn(new WorldBorder());
        assertThat(AutoBreakReach.visibleFace(outOfRange, level, TARGET)).isEmpty();

        Player player = player(true);
        Level occluded = level(hit(TARGET.north()));
        when(occluded.getWorldBorder()).thenReturn(new WorldBorder());
        assertThat(AutoBreakReach.visibleFace(player, occluded, TARGET)).isEmpty();

        WorldBorder border = new WorldBorder();
        border.setCenter(10_000.0, 10_000.0);
        border.setSize(16.0);
        Level outside = level(hit(TARGET));
        when(outside.getWorldBorder()).thenReturn(border);
        assertThat(AutoBreakReach.visibleFace(player, outside, TARGET)).isEmpty();
    }

    @Test
    void rejectsAMissedRaycast() {
        Player player = player(true);
        BlockHitResult miss = BlockHitResult.miss(EYES, Direction.NORTH, TARGET);
        Level level = level(miss);
        when(level.getWorldBorder()).thenReturn(new WorldBorder());

        assertThat(AutoBreakReach.visibleFace(player, level, TARGET)).isEmpty();
    }

    private static Player player(boolean inRange) {
        Player player = mock(Player.class);
        when(player.getEyePosition()).thenReturn(EYES);
        when(player.canInteractWithBlock(TARGET, 0.0)).thenReturn(inRange);
        return player;
    }

    private static Level level(BlockHitResult result) {
        Level level = mock(Level.class);
        when(level.clip(any())).thenReturn(result);
        when(level.getBlockState(TARGET)).thenReturn(Blocks.STONE.defaultBlockState());
        return level;
    }

    private static BlockHitResult hit(BlockPos position) {
        return new BlockHitResult(EYES, Direction.NORTH, position, false);
    }
}
