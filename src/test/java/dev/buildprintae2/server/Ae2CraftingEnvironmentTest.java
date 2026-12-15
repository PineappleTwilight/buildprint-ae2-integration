package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import org.junit.jupiter.api.Test;

class Ae2CraftingEnvironmentTest {
    @Test
    void carriedExcludesArmorAndOffhandSlots() {
        Inventory inventory = new Inventory(null);
        inventory.setItem(0, new ItemStack(Items.STONE, 2));
        inventory.setItem(35, new ItemStack(Items.STONE, 1));
        inventory.setItem(36, new ItemStack(Items.STONE, 3));
        inventory.setItem(40, new ItemStack(Items.STONE, 4));

        assertThat(new Ae2CraftingEnvironment().carried(player(inventory), Items.STONE)).isEqualTo(3);
    }

    @Test
    void carriedUsesComponentAwareMatching() {
        Inventory inventory = new Inventory(null);
        inventory.setItem(0, new ItemStack(Items.STONE, 2));
        ItemStack namedStone = new ItemStack(Items.STONE, 30);
        namedStone.set(DataComponents.CUSTOM_NAME, Component.literal("Not the requested stack"));
        inventory.setItem(1, namedStone);

        assertThat(new Ae2CraftingEnvironment().carried(player(inventory), Items.STONE)).isEqualTo(2);
    }

    @Test
    void sharedOrdinaryCountUsesTheSameSlotsAndComponentMatching() {
        Inventory inventory = new Inventory(null);
        inventory.setItem(0, new ItemStack(Items.STONE, 2));
        ItemStack namedStone = new ItemStack(Items.STONE, 30);
        namedStone.set(DataComponents.CUSTOM_NAME, Component.literal("Not the requested stack"));
        inventory.setItem(1, namedStone);
        inventory.setItem(36, new ItemStack(Items.STONE, 3));
        inventory.setItem(40, new ItemStack(Items.STONE, 4));

        assertThat(InventoryTopUpPlan.countMatchingOrdinarySlots(
                inventory, new ItemStack(Items.STONE))).isEqualTo(2);
    }

    private static ServerPlayer player(Inventory inventory) {
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getInventory()).thenReturn(inventory);
        return player;
    }
}
