package dev.buildprintae2.restock;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;

/** Incremental inclusive-bounds traversal with X fastest, then Z, then Y. */
public final class BuildAreaPositionCursor {
    private final BuildArea area;
    private int x;
    private int y;
    private int z;
    private boolean finished;

    public BuildAreaPositionCursor(BuildArea area) {
        this.area = area;
        this.x = area.minX();
        this.y = area.minY();
        this.z = area.minZ();
    }

    public List<BlockPos> next(int maximumPositions) {
        if (maximumPositions <= 0 || finished) {
            return List.of();
        }

        List<BlockPos> result = new ArrayList<>(Math.min(maximumPositions, 4096));
        while (result.size() < maximumPositions && !finished) {
            result.add(new BlockPos(x, y, z));
            advance();
        }
        return result;
    }

    public boolean isFinished() {
        return finished;
    }

    private void advance() {
        x++;
        if (x <= area.maxX()) {
            return;
        }
        x = area.minX();
        z++;
        if (z <= area.maxZ()) {
            return;
        }
        z = area.minZ();
        y++;
        if (y > area.maxY()) {
            finished = true;
        }
    }
}
