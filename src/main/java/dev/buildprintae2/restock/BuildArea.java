package dev.buildprintae2.restock;

import java.util.Optional;

import net.minecraft.core.BlockPos;

/** An inclusive world-space schematic bounding box. */
public record BuildArea(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    public static Optional<BuildArea> from(int[] bounds) {
        if (bounds == null || bounds.length != 6) {
            return Optional.empty();
        }
        BuildArea area = new BuildArea(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]);
        if (area.minX > area.maxX || area.minY > area.maxY || area.minZ > area.maxZ) {
            return Optional.empty();
        }
        return Optional.of(area);
    }

    public boolean contains(BlockPos position) {
        return position.getX() >= minX && position.getX() <= maxX
                && position.getY() >= minY && position.getY() <= maxY
                && position.getZ() >= minZ && position.getZ() <= maxZ;
    }
}
