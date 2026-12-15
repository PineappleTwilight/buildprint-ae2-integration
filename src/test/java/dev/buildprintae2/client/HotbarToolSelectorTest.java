package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.OptionalInt;

import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Blocks;

import org.junit.jupiter.api.Test;

class HotbarToolSelectorTest {
    @Test
    void selectsFastestSuitableToolForStone() {
        Inventory inventory = inventoryWith(
                tool(Items.WOODEN_PICKAXE, 2.0F, true),
                tool(Items.DIAMOND_SWORD, 15.0F, false),
                tool(Items.DIAMOND_PICKAXE, 8.0F, true));

        assertThat(select(inventory)).hasValue(2);
    }

    @Test
    void mainhandMiningEfficiencyModifiersAffectToolChoice() {
        ItemStack efficientDiamondPick = tool(Items.DIAMOND_PICKAXE, 8.0F, true);
        efficientDiamondPick.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
                .add(Attributes.MINING_EFFICIENCY, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("buildprint_ae2", "test_efficiency"),
                        25.0, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build());
        Inventory inventory = inventoryWith(tool(Items.NETHERITE_PICKAXE, 9.0F, true), efficientDiamondPick);

        assertThat(select(inventory)).hasValue(1);
    }

    @Test
    void skipsProtectedSlots() {
        Inventory inventory = inventoryWith(
                tool(Items.DIAMOND_PICKAXE, 8.0F, true), tool(Items.WOODEN_PICKAXE, 2.0F, true));

        assertThat(HotbarToolSelector.select(
                inventory, Blocks.STONE.defaultBlockState(), slot -> slot == 0)).hasValue(1);
    }

    @Test
    void keepsCurrentSlotWhenToolsTie() {
        Inventory inventory = inventoryWith(
                tool(Items.DIAMOND_PICKAXE, 8.0F, true), tool(Items.DIAMOND_PICKAXE, 8.0F, true));
        inventory.selected = 1;

        assertThat(select(inventory)).hasValue(1);
    }

    @Test
    void usesLowestSlotAsFinalTieBreak() {
        Inventory inventory = inventoryWith(
                tool(Items.DIAMOND_PICKAXE, 8.0F, true),
                tool(Items.DIAMOND_PICKAXE, 8.0F, true),
                tool(Items.DIAMOND_SWORD, 15.0F, false));
        inventory.selected = 2;

        assertThat(select(inventory)).hasValue(0);
    }

    @Test
    void skipsBlockWhenNoHotbarStackCanHarvestIt() {
        Inventory inventory = inventoryWith(tool(Items.DIAMOND_SWORD, 15.0F, false), ItemStack.EMPTY);

        assertThat(select(inventory)).isEmpty();
    }

    @Test
    void validatesAPreferredSlotWithoutRerankingIt() {
        Inventory inventory = inventoryWith(
                tool(Items.DIAMOND_SWORD, 15.0F, false),
                tool(Items.WOODEN_PICKAXE, 2.0F, true));

        assertThat(HotbarToolSelector.isSuitable(
                inventory, Blocks.STONE.defaultBlockState(), 0, slot -> false)).isFalse();
        assertThat(HotbarToolSelector.isSuitable(
                inventory, Blocks.STONE.defaultBlockState(), 1, slot -> false)).isTrue();
        assertThat(HotbarToolSelector.isSuitable(
                inventory, Blocks.STONE.defaultBlockState(), 1, slot -> true)).isFalse();
        assertThat(HotbarToolSelector.isSuitable(
                inventory, Blocks.STONE.defaultBlockState(), 9, slot -> false)).isFalse();
    }

    @Test
    void returnsNoSelectionWhenEveryUsableSlotIsProtected() {
        Inventory inventory = inventoryWith(tool(Items.DIAMOND_PICKAXE, 8.0F, true));

        assertThat(HotbarToolSelector.select(
                inventory, Blocks.STONE.defaultBlockState(), slot -> true)).isEmpty();
    }

    private static OptionalInt select(Inventory inventory) {
        return HotbarToolSelector.select(inventory, Blocks.STONE.defaultBlockState(), slot -> false);
    }

    private static ItemStack tool(net.minecraft.world.item.Item item, float speed, boolean correctForDrops) {
        ItemStack stack = new ItemStack(item);
        Tool.Rule rule = correctForDrops
                ? Tool.Rule.minesAndDrops(List.of(Blocks.STONE), speed)
                : Tool.Rule.overrideSpeed(List.of(Blocks.STONE), speed);
        stack.set(DataComponents.TOOL, new Tool(List.of(rule), 1.0F, 1));
        return stack;
    }

    private static Inventory inventoryWith(ItemStack... stacks) {
        Inventory inventory = new Inventory(null);
        for (int slot = 0; slot < stacks.length; slot++) {
            inventory.setItem(slot, stacks[slot]);
        }
        return inventory;
    }
}
