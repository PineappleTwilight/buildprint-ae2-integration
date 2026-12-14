package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.MEStorage;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import dev.buildprintae2.restock.RestockTarget;

import org.junit.jupiter.api.Test;

class WirelessRestockServiceTest {
    @Test
    void disconnectedTerminalMeansNoExtractionAttempt() {
        AtomicInteger extractionCalls = new AtomicInteger();
        WirelessRestockService service = new WirelessRestockService(
                player -> Optional.empty(),
                (energy, storage, key, amount, source) -> {
                    extractionCalls.incrementAndGet();
                    return amount;
                });

        int extracted = service.restock(null, List.of(new RestockTarget("minecraft:stone", 64)));

        assertThat(extracted).isZero();
        assertThat(extractionCalls).hasValue(0);
    }

    @Test
    void fullInventoryDoesNotExtractFromNetwork() {
        ServerPlayer player = mock(ServerPlayer.class);
        net.minecraft.world.entity.player.Inventory inventory = new net.minecraft.world.entity.player.Inventory(null);
        for (int slot = 0; slot < 36; slot++) {
            inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        org.mockito.Mockito.when(player.getInventory()).thenReturn(inventory);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(false);

        AtomicInteger extractionCalls = new AtomicInteger();
        WirelessRestockService service = new WirelessRestockService(
                ignored -> Optional.of(connection()),
                (energy, storage, key, amount, source) -> {
                    extractionCalls.incrementAndGet();
                    return amount;
                });

        int extracted = service.restock(player, List.of(new RestockTarget("minecraft:stone", 64)));

        assertThat(extracted).isZero();
        assertThat(extractionCalls).hasValue(0);
    }

    @Test
    void successfulTopUpIsIdempotentOnRetry() {
        ServerPlayer player = mock(ServerPlayer.class);
        net.minecraft.world.entity.player.Inventory inventory = new net.minecraft.world.entity.player.Inventory(null);
        org.mockito.Mockito.when(player.getInventory()).thenReturn(inventory);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(false);

        AtomicInteger extractionCalls = new AtomicInteger();
        WirelessRestockService service = new WirelessRestockService(
                ignored -> Optional.of(connection()),
                (energy, storage, key, amount, source) -> {
                    extractionCalls.incrementAndGet();
                    return amount;
                });
        List<RestockTarget> request = List.of(new RestockTarget("minecraft:stone", 64));

        assertThat(service.restock(player, request)).isEqualTo(64);
        assertThat(service.restock(player, request)).isZero();

        assertThat(extractionCalls).hasValue(1);
        assertThat(inventory.countItem(Items.STONE)).isEqualTo(64);
    }

    @Test
    void partialNetworkStockAddsOnlyWhatWasActuallyExtracted() {
        ServerPlayer player = mock(ServerPlayer.class);
        net.minecraft.world.entity.player.Inventory inventory = new net.minecraft.world.entity.player.Inventory(null);
        org.mockito.Mockito.when(player.getInventory()).thenReturn(inventory);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(false);

        WirelessRestockService service = new WirelessRestockService(
                ignored -> Optional.of(connection()),
                (energy, storage, key, amount, source) -> Math.min(7, amount));

        int extracted = service.restock(player, List.of(new RestockTarget("minecraft:stone", 64)));

        assertThat(extracted).isEqualTo(7);
        assertThat(inventory.countItem(Items.STONE)).isEqualTo(7);
    }

    @Test
    void creativeModeNeverFindsATerminalOrExtracts() {
        ServerPlayer player = mock(ServerPlayer.class);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(true);
        AtomicInteger terminalLookups = new AtomicInteger();
        AtomicInteger extractionCalls = new AtomicInteger();
        WirelessRestockService service = new WirelessRestockService(
                ignored -> {
                    terminalLookups.incrementAndGet();
                    return Optional.of(connection());
                },
                (energy, storage, key, amount, source) -> {
                    extractionCalls.incrementAndGet();
                    return amount;
                });

        int extracted = service.restock(player, List.of(new RestockTarget("minecraft:stone", 64)));

        assertThat(extracted).isZero();
        assertThat(terminalLookups).hasValue(0);
        assertThat(extractionCalls).hasValue(0);
    }

    @Test
    void unknownItemIdsAreRejectedBeforeTerminalLookup() {
        ServerPlayer player = mock(ServerPlayer.class);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(false);
        AtomicInteger terminalLookups = new AtomicInteger();
        WirelessRestockService service = new WirelessRestockService(
                ignored -> {
                    terminalLookups.incrementAndGet();
                    return Optional.of(connection());
                },
                (energy, storage, key, amount, source) -> amount);

        int extracted = service.restock(player, List.of(new RestockTarget("test:not_registered", 64)));

        assertThat(extracted).isZero();
        assertThat(terminalLookups).hasValue(0);
    }

    @Test
    void remainingDeficitAfterExtractionIsHandedToTheCraftingHook() {
        ServerPlayer player = mock(ServerPlayer.class);
        net.minecraft.world.entity.player.Inventory inventory = new net.minecraft.world.entity.player.Inventory(null);
        org.mockito.Mockito.when(player.getInventory()).thenReturn(inventory);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(false);

        java.util.List<Long> requested = new java.util.ArrayList<>();
        WirelessRestockService service = new WirelessRestockService(
                ignored -> Optional.of(connection()),
                (energy, storage, key, amount, source) -> Math.min(7, amount),
                craftingHook(requested));

        service.restock(player, List.of(new RestockTarget("minecraft:stone", 64)));

        assertThat(requested).containsExactly(57L);
    }

    @Test
    void zeroNetworkStockStillRequestsTheWholeDeficit() {
        ServerPlayer player = mock(ServerPlayer.class);
        net.minecraft.world.entity.player.Inventory inventory = new net.minecraft.world.entity.player.Inventory(null);
        org.mockito.Mockito.when(player.getInventory()).thenReturn(inventory);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(false);

        java.util.List<Long> requested = new java.util.ArrayList<>();
        WirelessRestockService service = new WirelessRestockService(
                ignored -> Optional.of(connection()),
                (energy, storage, key, amount, source) -> 0,
                craftingHook(requested));

        service.restock(player, List.of(new RestockTarget("minecraft:stone", 64)));

        assertThat(requested).containsExactly(64L);
    }

    @Test
    void fullInventoryNeverRequestsCrafting() {
        ServerPlayer player = mock(ServerPlayer.class);
        net.minecraft.world.entity.player.Inventory inventory = new net.minecraft.world.entity.player.Inventory(null);
        for (int slot = 0; slot < 36; slot++) {
            inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        org.mockito.Mockito.when(player.getInventory()).thenReturn(inventory);
        org.mockito.Mockito.when(player.isCreative()).thenReturn(false);

        java.util.List<Long> requested = new java.util.ArrayList<>();
        WirelessRestockService service = new WirelessRestockService(
                ignored -> Optional.of(connection()),
                (energy, storage, key, amount, source) -> amount,
                craftingHook(requested));

        service.restock(player, List.of(new RestockTarget("minecraft:stone", 64)));

        assertThat(requested).isEmpty();
    }

    private static CraftingHook craftingHook(java.util.List<Long> requested) {
        return new CraftingHook() {
            @Override
            public long pendingAmount(java.util.UUID playerId, String itemId) {
                return 0;
            }

            @Override
            public void requestAutomaticCraft(Player player, WirelessConnection connection,
                    net.minecraft.world.item.Item item, String itemId, long amount) {
                requested.add(amount);
            }
        };
    }

    private static WirelessConnection connection() {
        return new WirelessConnection() {
            @Override
            public IEnergySource energy() {
                return null;
            }

            @Override
            public MEStorage inventory() {
                return null;
            }

            @Override
            public IActionSource actionSource() {
                return null;
            }

            @Override
            public appeng.api.networking.IGridNode actionableNode() {
                return null;
            }
        };
    }
}
