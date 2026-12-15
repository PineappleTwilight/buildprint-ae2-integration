package dev.buildprintae2.client;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Validates ordinary interaction range and a collision-ray hit before mining. */
final class AutoBreakReach {
    private AutoBreakReach() {
    }

    static Optional<Direction> visibleFace(Player player, Level level, BlockPos position) {
        if (!level.getWorldBorder().isWithinBounds(position)
                || !player.canInteractWithBlock(position, 0.0)) {
            return Optional.empty();
        }

        VoxelShape outline = level.getBlockState(position).getShape(
                level, position, CollisionContext.of(player));
        if (outline.isEmpty()) {
            return Optional.empty();
        }

        Vec3 eyes = player.getEyePosition();
        Vec3 targetPoint = Vec3.atLowerCornerOf(position).add(outline.bounds().getCenter());
        BlockHitResult hit = level.clip(new ClipContext(
                eyes, targetPoint, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !position.equals(hit.getBlockPos())) {
            return Optional.empty();
        }
        return Optional.of(hit.getDirection());
    }
}
