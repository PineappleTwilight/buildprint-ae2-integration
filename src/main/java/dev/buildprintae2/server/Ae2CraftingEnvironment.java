package dev.buildprintae2.server;

import java.util.concurrent.Future;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Live AE2 implementation of {@link CraftingEnvironment}. */
final class Ae2CraftingEnvironment implements CraftingEnvironment {
    private static final Logger LOGGER = LoggerFactory.getLogger(Ae2CraftingEnvironment.class);

    @Override
    public boolean isConnected(WirelessConnection connection) {
        if (connection == null) {
            return false;
        }
        IGridNode node = connection.actionableNode();
        if (node == null || node.getGrid() == null) {
            return false;
        }
        return connection.inventory() != null && connection.grid().getCraftingService() != null;
    }

    @Override
    public boolean isCraftable(WirelessConnection connection, Item item) {
        ICraftingService crafting = craftingService(connection);
        AEItemKey key = AEItemKey.of(item);
        return crafting != null && key != null && crafting.isCraftable(key);
    }

    @Override
    public Future<ICraftingPlan> begin(ServerPlayer player, WirelessConnection connection,
            PlayerCraftingRequester requester, Item item, long amount) {
        ICraftingService crafting = craftingService(connection);
        AEItemKey key = AEItemKey.of(item);
        if (crafting == null || key == null || player == null) {
            return null;
        }
        return crafting.beginCraftingCalculation(player.level(), requester, key, amount,
                CalculationStrategy.REPORT_MISSING_ITEMS);
    }

    @Override
    public ICraftingSubmitResult submit(WirelessConnection connection, ICraftingPlan plan,
            PlayerCraftingRequester requester) {
        ICraftingService crafting = craftingService(connection);
        if (crafting == null) {
            return null;
        }
        return crafting.submitJob(plan, requester, null, true, connection.actionSource());
    }

    @Override
    public long carried(ServerPlayer player, Item item) {
        if (player == null || item == null || player.getInventory() == null) {
            return 0;
        }
        return InventoryTopUpPlan.countMatchingOrdinarySlots(
                player.getInventory(), new ItemStack(item));
    }

    @Override
    public long stock(WirelessConnection connection, Item item) {
        if (connection == null) {
            return 0;
        }
        MEStorage storage = connection.inventory();
        AEItemKey key = AEItemKey.of(item);
        if (storage == null || key == null) {
            return 0;
        }
        try {
            return Math.max(0, storage.getAvailableStacks().get(key));
        } catch (RuntimeException exception) {
            LOGGER.debug("Could not read ME stock for {}", item, exception);
            return 0;
        }
    }

    private static ICraftingService craftingService(WirelessConnection connection) {
        if (connection == null) {
            return null;
        }
        IGrid grid = connection.grid();
        return grid == null ? null : grid.getCraftingService();
    }
}
