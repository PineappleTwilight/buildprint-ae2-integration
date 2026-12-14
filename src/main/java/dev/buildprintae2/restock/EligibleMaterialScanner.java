package dev.buildprintae2.restock;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/** Selects block items with at least one currently support-ready schematic position. */
public final class EligibleMaterialScanner {
    private EligibleMaterialScanner() {
    }

    public static Map<String, MaterialRank> scan(
            LevelReader level, BlockPos playerPosition, Iterable<SchematicPosition> positions) {
        Map<String, MaterialRank> bestByItem = new LinkedHashMap<>();
        for (SchematicPosition candidate : positions) {
            if (candidate == null || candidate.expectedState() == null || candidate.position() == null) {
                continue;
            }

            BlockState expected = candidate.expectedState();
            if (!(expected.getBlock().asItem() instanceof BlockItem)) {
                continue;
            }

            boolean canSurvive;
            try {
                canSurvive = expected.canSurvive(level, candidate.position());
            } catch (RuntimeException exception) {
                continue;
            }
            if (!canSurvive) {
                continue;
            }

            String itemId = BuiltInRegistries.ITEM.getKey(expected.getBlock().asItem()).toString();
            MaterialRank rank = new MaterialRank(
                    candidate.position().getY(),
                    candidate.position().distSqr(playerPosition),
                    candidate.materialOrder());
            bestByItem.merge(itemId, rank,
                    (current, proposed) -> proposed.compareTo(current) < 0 ? proposed : current);
        }
        return bestByItem;
    }
}
