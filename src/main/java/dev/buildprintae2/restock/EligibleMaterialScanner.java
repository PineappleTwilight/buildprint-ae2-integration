package dev.buildprintae2.restock;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Selects BuildPrint material items with at least one currently support-ready schematic position.
 *
 * The material identity arrives as the canonical {@link SchematicPosition#itemId()} so decomposed
 * cells (redstone wire, crops, potted plants, wall variants) count as the item the player supplies.
 * Survival eligibility still comes from the complete expected block state, so a dependent block is
 * only eligible where its support currently exists.
 */
public final class EligibleMaterialScanner {
    private EligibleMaterialScanner() {
    }

    public static Map<String, MaterialRank> scan(
            LevelReader level, BlockPos playerPosition, Iterable<SchematicPosition> positions) {
        Map<String, MaterialRank> bestByItem = new LinkedHashMap<>();
        if (level == null || playerPosition == null || positions == null) {
            return bestByItem;
        }

        for (SchematicPosition candidate : positions) {
            if (candidate == null || candidate.expectedState() == null || candidate.position() == null
                    || candidate.itemId() == null || candidate.itemId().isBlank()) {
                continue;
            }

            boolean canSurvive;
            try {
                canSurvive = candidate.expectedState().canSurvive(level, candidate.position());
            } catch (RuntimeException exception) {
                continue;
            }
            if (!canSurvive) {
                continue;
            }

            MaterialRank rank = new MaterialRank(
                    candidate.position().getY(),
                    candidate.position().distSqr(playerPosition),
                    candidate.materialOrder());
            bestByItem.merge(candidate.itemId(), rank,
                    (current, proposed) -> proposed.compareTo(current) < 0 ? proposed : current);
        }
        return bestByItem;
    }
}