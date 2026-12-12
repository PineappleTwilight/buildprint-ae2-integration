package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import org.junit.jupiter.api.Test;

class InventoryTopUpPlanTest {
    @Test
    void countsOnlyMatchingDefaultComponentStacksTowardDeficit() {
        Inventory inventory = new Inventory(null);
        inventory.setItem(0, new ItemStack(Items.STONE, 20));
        ItemStack namedStone = new ItemStack(Items.STONE, 30);
        namedStone.set(DataComponents.CUSTOM_NAME, Component.literal("Not the requested stack"));
        inventory.setItem(1, namedStone);

        InventoryTopUpPlan plan = InventoryTopUpPlan.create(
                inventory, new ItemStack(Items.STONE), 64);

        assertThat(plan.deficit()).isEqualTo(44);
        assertThat(plan.extractLimit()).isEqualTo(44);
    }

    @Test
    void fillsMatchingPartialStacksBeforeEmptySlots() {
        Inventory inventory = new Inventory(null);
        inventory.setItem(5, new ItemStack(Items.STONE, 10));
        inventory.setItem(1, ItemStack.EMPTY);

        InventoryTopUpPlan plan = InventoryTopUpPlan.create(
                inventory, new ItemStack(Items.STONE), 64);

        assertThat(plan.extractLimit()).isEqualTo(54);
        assertThat(plan.deposits()).containsExactly(new SlotDeposit(5, 54));
    }

    @Test
    void usesEmptyOrdinaryInventorySlotsWhenNeeded() {
        Inventory inventory = new Inventory(null);
        for (int slot = 1; slot < 36; slot++) {
            inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
        }

        InventoryTopUpPlan plan = InventoryTopUpPlan.create(
                inventory, new ItemStack(Items.STONE), 64);

        assertThat(plan.extractLimit()).isEqualTo(64);
        assertThat(plan.deposits()).containsExactly(new SlotDeposit(0, 64));
    }

    @Test
    void plansNothingWhenInventoryHasNoRoom() {
        Inventory inventory = new Inventory(null);
        for (int slot = 0; slot < 36; slot++) {
            inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
        }

        InventoryTopUpPlan plan = InventoryTopUpPlan.create(
                inventory, new ItemStack(Items.STONE), 64);

        assertThat(plan.deficit()).isEqualTo(64);
        assertThat(plan.extractLimit()).isZero();
        assertThat(plan.deposits()).isEmpty();
    }

    @Test
    void appliesOnlyActuallyExtractedItemsAndRetryHasNoDeficit() {
        Inventory inventory = new Inventory(null);
        inventory.setItem(0, new ItemStack(Items.STONE, 10));
        ItemStack requested = new ItemStack(Items.STONE);
        InventoryTopUpPlan plan = InventoryTopUpPlan.create(inventory, requested, 64);

        plan.apply(inventory, requested, 30);

        assertThat(inventory.getItem(0).getCount()).isEqualTo(40);
        assertThat(inventory.countItem(Items.STONE)).isEqualTo(40);

        InventoryTopUpPlan secondPlan = InventoryTopUpPlan.create(inventory, requested, 64);
        secondPlan.apply(inventory, requested, secondPlan.extractLimit());

        assertThat(inventory.countItem(Items.STONE)).isEqualTo(64);
        assertThat(InventoryTopUpPlan.create(inventory, requested, 64).extractLimit()).isZero();
    }

    @Test
    void componentMismatchesNeverShareDestinationStacks() {
        Inventory inventory = new Inventory(null);
        ItemStack namedStone = new ItemStack(Items.STONE, 1);
        namedStone.set(DataComponents.CUSTOM_NAME, Component.literal("Keep separate"));
        inventory.setItem(0, namedStone);

        InventoryTopUpPlan plan = InventoryTopUpPlan.create(
                inventory, new ItemStack(Items.STONE), 64);
        plan.apply(inventory, new ItemStack(Items.STONE), 64);

        assertThat(inventory.getItem(0)).isSameAs(namedStone);
        assertThat(inventory.getItem(0).getCount()).isEqualTo(1);
        assertThat(inventory.getItem(1).getCount()).isEqualTo(64);
        assertThat(inventory.getItem(1).has(DataComponents.CUSTOM_NAME)).isFalse();
    }
}
