package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import appeng.api.networking.crafting.CraftingSubmitErrorCode;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import org.junit.jupiter.api.Test;

import dev.buildprintae2.network.CraftQueueTarget;
import dev.buildprintae2.network.QueueCraftingRequestPayload;

class CraftingSessionManagerTest {
    private final UUID playerId = UUID.randomUUID();
    private final AtomicLong gameTime = new AtomicLong();
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final ServerPlayer player = player();
    private final WirelessConnection connection = new WirelessConnection() {
        @Override
        public appeng.api.networking.energy.IEnergySource energy() {
            return null;
        }

        @Override
        public appeng.api.storage.MEStorage inventory() {
            return null;
        }

        @Override
        public appeng.api.networking.security.IActionSource actionSource() {
            return null;
        }

        @Override
        public appeng.api.networking.IGridNode actionableNode() {
            return null;
        }
    };
    private final FakeEnvironment environment = new FakeEnvironment();
    private final CraftingSessionManager manager = new CraftingSessionManager(
            ignored -> Optional.of(connection), enabled::get, environment);

    @Test
    void automaticRequestStartsOnlyAfterATickAndSubtractsPendingWork() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 10);

        assertThat(environment.begins).isEmpty();

        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.begins).hasSize(1);
        assertThat(environment.begins.get(0).amount).isEqualTo(10);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isEqualTo(10);

        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 10);
        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.begins).hasSize(1);
    }

    @Test
    void nonBlockItemsAreNeverCrafted() {
        manager.requestAutomaticCraft(player, connection, Items.DIAMOND, "minecraft:diamond", 10);
        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.begins).isEmpty();
        assertThat(manager.pendingAmount(playerId, "minecraft:diamond")).isZero();
    }

    @Test
    void disabledSettingNeverStartsCrafting() {
        enabled.set(false);
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 10);
        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.begins).isEmpty();
    }

    @Test
    void activeWorkIsCappedAtSixteenAndQueueAdvancesFifo() {
        List<Item> items = blockItems(17);
        for (Item item : items) {
            manager.requestAutomaticCraft(player, connection, item, idOf(item), 1);
        }

        manager.tick(gameTime.get(), id -> player);
        assertThat(environment.begins).hasSize(16);

        for (int i = 0; i < 16; i++) {
            environment.begins.get(i).future.complete(validPlan());
        }
        manager.tick(gameTime.get(), id -> player);
        assertThat(environment.links).hasSize(16);

        manager.onJobStateChange(manager.session(playerId), environment.links.get(0));
        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.begins).hasSize(17);
        assertThat(environment.begins.get(16).item).isEqualTo(items.get(16));
    }

    @Test
    void cooledQueueHeadDoesNotBlockLaterEligibleEntriesAndPreservesFifo() {
        manager.requestManualCraft(player, List.of(
                new CraftQueueTarget("minecraft:stone", 1),
                new CraftQueueTarget("minecraft:dirt", 1),
                new CraftQueueTarget("minecraft:cobblestone", 1)));
        manager.session(playerId).setCooldown("minecraft:stone", gameTime.get(), 200);
        int craftabilityChecksBeforeTick = environment.craftabilityChecks;

        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.craftabilityChecks - craftabilityChecksBeforeTick).isEqualTo(2);
        assertThat(environment.begins).hasSize(2);
        assertThat(environment.begins.get(0).item).isEqualTo(Items.DIRT);
        assertThat(environment.begins.get(1).item).isEqualTo(Items.COBBLESTONE);
        assertThat(manager.session(playerId).queue())
                .extracting(PlayerCraftingSession.PendingCraft::itemId)
                .containsExactly("minecraft:stone");
    }

    @Test
    void distinctTypesAreCappedAtSixtyFour() {
        List<Item> items = blockItems(65);
        for (int i = 0; i < 64; i++) {
            manager.requestAutomaticCraft(player, connection, items.get(i), idOf(items.get(i)), 1);
        }
        manager.requestAutomaticCraft(player, connection, items.get(64), idOf(items.get(64)), 1);

        assertThat(manager.pendingAmount(playerId, idOf(items.get(64)))).isZero();
        assertThat(manager.session(playerId).trackedTypeCount()).isEqualTo(64);
    }

    @Test
    void planningFailureStartsA200TickCooldown() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.completeExceptionally(new IllegalStateException("boom"));

        gameTime.set(100);
        manager.tick(gameTime.get(), id -> player);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();

        gameTime.set(299);
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        assertThat(environment.begins).hasSize(1);

        gameTime.set(300);
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        assertThat(environment.begins).hasSize(2);
    }

    @Test
    void simulationPlansAreRejectedAndCoolDown() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        ICraftingPlan simulation = mock(ICraftingPlan.class);
        when(simulation.simulation()).thenReturn(true);
        when(simulation.missingItems()).thenReturn(new KeyCounter());
        environment.begins.get(0).future.complete(simulation);

        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.submits).isZero();
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();
        assertThat(manager.session(playerId).isOnCooldown("minecraft:stone", gameTime.get() + 199)).isTrue();
    }

    @Test
    void plansWithMissingIngredientsAreRejected() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        ICraftingPlan missing = mock(ICraftingPlan.class);
        when(missing.simulation()).thenReturn(false);
        KeyCounter missingItems = new KeyCounter();
        missingItems.add(AEItemKey.of(Items.DIRT), 1);
        when(missing.missingItems()).thenReturn(missingItems);
        environment.begins.get(0).future.complete(missing);

        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.submits).isZero();
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();
    }

    @Test
    void submissionFailureClearsPendingWorkAndCoolsDown() {
        environment.submit = plan -> {
            ICraftingSubmitResult failure = mock(ICraftingSubmitResult.class);
            when(failure.successful()).thenReturn(false);
            when(failure.errorCode()).thenReturn(CraftingSubmitErrorCode.CPU_BUSY);
            return failure;
        };
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.complete(validPlan());

        manager.tick(gameTime.get(), id -> player);

        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();
        assertThat(manager.session(playerId).isOnCooldown("minecraft:stone", gameTime.get())).isTrue();
    }

    @Test
    void logoutCancelsPendingCalculations() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        Future<ICraftingPlan> future = environment.begins.get(0).future;

        manager.onPlayerLoggedOut(playerId);

        assertThat(future).isCancelled();
        assertThat(manager.session(playerId)).isNull();
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();
    }

    @Test
    void logoutCancelsSubmittedLinks() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.complete(validPlan());
        manager.tick(gameTime.get(), id -> player);

        manager.onPlayerLoggedOut(playerId);

        verify(environment.links.get(0)).cancel();
    }

    @Test
    void disablingTheSettingCancelsActiveWorkOnTheNextTick() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        Future<ICraftingPlan> future = environment.begins.get(0).future;

        enabled.set(false);
        manager.tick(gameTime.get(), id -> player);

        assertThat(future).isCancelled();
        assertThat(manager.session(playerId)).isNull();
    }

    @Test
    void losingTheTerminalConnectionCancelsActiveWork() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        Future<ICraftingPlan> future = environment.begins.get(0).future;

        environment.connected = false;
        manager.tick(gameTime.get(), id -> player);

        assertThat(future).isCancelled();
        assertThat(manager.session(playerId)).isNull();
    }

    @Test
    void serverStopCancelsEverything() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        Future<ICraftingPlan> future = environment.begins.get(0).future;

        manager.onServerStopping();

        assertThat(future).isCancelled();
        assertThat(manager.session(playerId)).isNull();
    }

    @Test
    void manualDeficitSubtractsCarriedStockAndPending() {
        environment.carried.put(Items.STONE, 5L);
        environment.stock.put(Items.STONE, 20L);
        List<CraftQueueTarget> targets = List.of(new CraftQueueTarget("minecraft:stone", 100));

        CraftingSessionManager.ManualQueueResult first = manager.requestManualCraft(player, targets);
        CraftingSessionManager.ManualQueueResult second = manager.requestManualCraft(player, targets);

        assertThat(first.queued()).isEqualTo(1);
        assertThat(second.alreadyAvailable()).isEqualTo(1);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isEqualTo(75);

        manager.tick(gameTime.get(), id -> player);
        assertThat(environment.begins).hasSize(1);
        assertThat(environment.begins.get(0).amount).isEqualTo(75);
    }

    @Test
    void manualRequestRejectsUnsupportedEntries() {
        CraftingSessionManager.ManualQueueResult result = manager.requestManualCraft(player, List.of(
                new CraftQueueTarget("minecraft:diamond", 1),
                new CraftQueueTarget("test:not_registered", 1),
                new CraftQueueTarget("minecraft:stone", 0),
                new CraftQueueTarget("minecraft:stone", QueueCraftingRequestPayload.MAX_AMOUNT + 1)));

        assertThat(result.queued()).isZero();
        assertThat(result.unsupported()).isEqualTo(4);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();
    }

    @Test
    void manualRequestWithoutATerminalIsRejected() {
        CraftingSessionManager withoutTerminal = new CraftingSessionManager(
                ignored -> Optional.empty(), enabled::get, environment);

        CraftingSessionManager.ManualQueueResult result = withoutTerminal.requestManualCraft(
                player, List.of(new CraftQueueTarget("minecraft:stone", 10)));

        assertThat(result.queued()).isZero();
        assertThat(result.unsupported()).isEqualTo(1);
    }

    @Test
    void manualQueueOverflowIsReportedAtTheDistinctTypeLimit() {
        List<Item> items = blockItems(65);
        List<CraftQueueTarget> first = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            first.add(new CraftQueueTarget(idOf(items.get(i)), 1));
        }

        assertThat(manager.requestManualCraft(player, first).queued()).isEqualTo(64);
        CraftingSessionManager.ManualQueueResult overflow = manager.requestManualCraft(
                player, List.of(new CraftQueueTarget(idOf(items.get(64)), 1)));

        assertThat(overflow.queued()).isZero();
        assertThat(overflow.overflow()).isEqualTo(1);
    }

    @Test
    void supplyArrivingBeforePlanningShrinksTheQueuedAmount() {
        manager.requestManualCraft(player, List.of(new CraftQueueTarget("minecraft:stone", 100)));
        environment.carried.put(Items.STONE, 10L);
        environment.stock.put(Items.STONE, 5L);

        manager.tick(gameTime.get(), id -> player);

        assertThat(environment.begins).hasSize(1);
        assertThat(environment.begins.get(0).amount).isEqualTo(85);
    }

    @Test
    void pendingOutputCountsUntilAe2ReportsJobCompletion() {
        manager.requestManualCraft(player, List.of(new CraftQueueTarget("minecraft:stone", 10)));
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.complete(validPlan());
        manager.tick(gameTime.get(), id -> player);

        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isEqualTo(10);

        manager.onJobStateChange(manager.session(playerId), environment.links.get(0));

        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();
    }

    @Test
    void manualRequestsRespectAnItemCooldown() {
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 1);
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.completeExceptionally(new IllegalStateException("boom"));
        manager.tick(gameTime.get(), id -> player);

        CraftingSessionManager.ManualQueueResult result = manager.requestManualCraft(
                player, List.of(new CraftQueueTarget("minecraft:stone", 10)));

        assertThat(result.queued()).isZero();
        assertThat(result.overflow()).isEqualTo(1);
    }

    @Test
    void completedJobsAreRemovedByTheirLink() {
        manager.requestManualCraft(player, List.of(new CraftQueueTarget("minecraft:stone", 1)));
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.complete(validPlan());
        manager.tick(gameTime.get(), id -> player);
        ICraftingLink link = environment.links.get(0);

        manager.onJobStateChange(manager.session(playerId), mock(ICraftingLink.class));

        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isEqualTo(1);
        manager.onJobStateChange(manager.session(playerId), link);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isZero();
    }

    @Test
    void simulatedCraftedOutputDoesNotReducePendingSupply() {
        manager.requestManualCraft(player, List.of(new CraftQueueTarget("minecraft:stone", 10)));
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.complete(validPlan());
        manager.tick(gameTime.get(), id -> player);
        ICraftingLink link = environment.links.get(0);

        appeng.api.storage.MEStorage storage = mock(appeng.api.storage.MEStorage.class);
        when(storage.insert(any(), anyLong(), any(), any())).thenReturn(4L);
        manager.session(playerId).connection(new WirelessConnection() {
            @Override
            public appeng.api.networking.energy.IEnergySource energy() {
                return null;
            }

            @Override
            public appeng.api.storage.MEStorage inventory() {
                return storage;
            }

            @Override
            public appeng.api.networking.security.IActionSource actionSource() {
                return null;
            }

            @Override
            public appeng.api.networking.IGridNode actionableNode() {
                return null;
            }
        });

        long inserted = manager.session(playerId).requester().insertCraftedItems(
                link, AEItemKey.of(Items.STONE), 4, appeng.api.config.Actionable.SIMULATE);

        assertThat(inserted).isEqualTo(4);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isEqualTo(10);
    }

    @Test
    void automaticDeficitSubtractsRemainingStockAndPending() {
        environment.stock.put(Items.STONE, 3L);

        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 10);
        manager.tick(gameTime.get(), id -> player);
        manager.requestAutomaticCraft(player, connection, Items.STONE, "minecraft:stone", 10);

        assertThat(environment.begins).hasSize(1);
        assertThat(environment.begins.get(0).amount).isEqualTo(7);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isEqualTo(7);
    }

    @Test
    void partialCraftedOutputReducesPendingSupply() {
        manager.requestManualCraft(player, List.of(new CraftQueueTarget("minecraft:stone", 10)));
        manager.tick(gameTime.get(), id -> player);
        environment.begins.get(0).future.complete(validPlan());
        manager.tick(gameTime.get(), id -> player);
        ICraftingLink link = environment.links.get(0);

        appeng.api.storage.MEStorage storage = mock(appeng.api.storage.MEStorage.class);
        when(storage.insert(any(), anyLong(), any(), any())).thenReturn(4L);
        manager.session(playerId).connection(new WirelessConnection() {
            @Override
            public appeng.api.networking.energy.IEnergySource energy() {
                return null;
            }

            @Override
            public appeng.api.storage.MEStorage inventory() {
                return storage;
            }

            @Override
            public appeng.api.networking.security.IActionSource actionSource() {
                return null;
            }

            @Override
            public appeng.api.networking.IGridNode actionableNode() {
                return null;
            }
        });

        long inserted = manager.session(playerId).requester().insertCraftedItems(
                link, AEItemKey.of(Items.STONE), 4, appeng.api.config.Actionable.MODULATE);

        assertThat(inserted).isEqualTo(4);
        assertThat(manager.pendingAmount(playerId, "minecraft:stone")).isEqualTo(6);
        environment.stock.put(Items.STONE, 4L);
        CraftingSessionManager.ManualQueueResult retry = manager.requestManualCraft(
                player, List.of(new CraftQueueTarget("minecraft:stone", 10)));
        assertThat(retry.queued()).isZero();
        assertThat(retry.alreadyAvailable()).isEqualTo(1);
    }

    private ServerPlayer player() {
        ServerPlayer mockPlayer = mock(ServerPlayer.class);
        ServerLevel level = mock(ServerLevel.class);
        when(mockPlayer.getUUID()).thenReturn(playerId);
        when(mockPlayer.level()).thenReturn(level);
        when(level.getGameTime()).thenAnswer(invocation -> gameTime.get());
        return mockPlayer;
    }

    private static ICraftingPlan validPlan() {
        ICraftingPlan plan = mock(ICraftingPlan.class);
        when(plan.simulation()).thenReturn(false);
        when(plan.missingItems()).thenReturn(new KeyCounter());
        return plan;
    }

    private static List<Item> blockItems(int count) {
        List<Item> items = new ArrayList<>(count);
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof BlockItem) {
                items.add(item);
                if (items.size() == count) {
                    break;
                }
            }
        }
        if (items.size() != count) {
            throw new IllegalStateException("Not enough block items registered");
        }
        return items;
    }

    private static String idOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    private static final class FakeEnvironment implements CraftingEnvironment {
        boolean connected = true;
        final Map<Item, Long> carried = new HashMap<>();
        final Map<Item, Long> stock = new HashMap<>();
        final List<BeginCall> begins = new ArrayList<>();
        final List<ICraftingLink> links = new ArrayList<>();
        int craftabilityChecks;
        int submits;
        Function<ICraftingPlan, ICraftingSubmitResult> submit = plan -> {
            ICraftingLink link = mock(ICraftingLink.class);
            links.add(link);
            ICraftingSubmitResult result = mock(ICraftingSubmitResult.class);
            when(result.successful()).thenReturn(true);
            when(result.link()).thenReturn(link);
            return result;
        };

        @Override
        public boolean isConnected(WirelessConnection connection) {
            return connected;
        }

        @Override
        public boolean isCraftable(WirelessConnection connection, Item item) {
            craftabilityChecks++;
            return true;
        }

        @Override
        public Future<ICraftingPlan> begin(ServerPlayer player, WirelessConnection connection,
                PlayerCraftingRequester requester, Item item, long amount) {
            CompletableFuture<ICraftingPlan> future = new CompletableFuture<>();
            begins.add(new BeginCall(item, amount, future));
            return future;
        }

        @Override
        public ICraftingSubmitResult submit(WirelessConnection connection, ICraftingPlan plan,
                PlayerCraftingRequester requester) {
            submits++;
            return submit.apply(plan);
        }

        @Override
        public long carried(ServerPlayer player, Item item) {
            return carried.getOrDefault(item, 0L);
        }

        @Override
        public long stock(WirelessConnection connection, Item item) {
            return stock.getOrDefault(item, 0L);
        }
    }

    private record BeginCall(Item item, long amount, CompletableFuture<ICraftingPlan> future) {
    }
}
