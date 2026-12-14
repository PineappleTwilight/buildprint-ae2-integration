package dev.buildprintae2.restock;

import java.util.Optional;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** Converts BuildPrint's serialized block-state IDs to their placeable item IDs. */
public final class ExpectedBlockState {
    private ExpectedBlockState() {
    }

    public static Optional<BlockState> parse(String blockState) {
        if (blockState == null || blockState.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(BlockStateParser.parseForBlock(
                    BuiltInRegistries.BLOCK.asLookup(), blockState, false).blockState());
        } catch (CommandSyntaxException exception) {
            return Optional.empty();
        }
    }

    public static Optional<String> itemIdFromBlockState(String blockState) {
        if (blockState == null) {
            return Optional.empty();
        }

        int propertiesStart = blockState.indexOf('[');
        String blockId = propertiesStart >= 0 ? blockState.substring(0, propertiesStart) : blockState;
        ResourceLocation location = ResourceLocation.tryParse(blockId);
        if (location == null) {
            return Optional.empty();
        }

        return BuiltInRegistries.BLOCK.getOptional(location)
                .map(block -> block.asItem())
                .filter(item -> item != Items.AIR)
                .map(BuiltInRegistries.ITEM::getKey)
                .map(ResourceLocation::toString);
    }
}
