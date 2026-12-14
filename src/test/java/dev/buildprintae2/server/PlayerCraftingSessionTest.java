package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import appeng.api.networking.crafting.ICraftingPlan;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import org.junit.jupiter.api.Test;

class PlayerCraftingSessionTest {
    private final PlayerCraftingSession session =
            new PlayerCraftingSession(UUID.randomUUID(), mock(ServerPlayer.class), null);

    @Test
    void pendingAmountSumsQueuedAndActiveWork() {
        session.queue().add(new PlayerCraftingSession.PendingCraft(
                Items.STONE, "minecraft:stone", 10, 0, 0));
        session.queue().add(new PlayerCraftingSession.PendingCraft(
                Items.DIRT, "minecraft:dirt", 5, 0, 0));
        session.activeJobs().add(new PlayerCraftingSession.ActiveCraft(
                new PlayerCraftingSession.PendingCraft(Items.STONE, "minecraft:stone", 7, 0, 0),
                new CompletableFuture<>()));

        assertThat(session.pendingAmount("minecraft:stone")).isEqualTo(17);
        assertThat(session.pendingAmount("minecraft:dirt")).isEqualTo(5);
        assertThat(session.pendingAmount("minecraft:gravel")).isZero();
    }

    @Test
    void trackedTypeCountCountsDistinctTypesAcrossQueueAndActiveWork() {
        session.queue().add(new PlayerCraftingSession.PendingCraft(
                Items.STONE, "minecraft:stone", 1, 0, 0));
        session.queue().add(new PlayerCraftingSession.PendingCraft(
                Items.STONE, "minecraft:stone", 1, 0, 0));
        session.activeJobs().add(new PlayerCraftingSession.ActiveCraft(
                new PlayerCraftingSession.PendingCraft(Items.DIRT, "minecraft:dirt", 1, 0, 0),
                new CompletableFuture<>()));

        assertThat(session.trackedTypeCount()).isEqualTo(2);
        assertThat(session.tracksType("minecraft:stone")).isTrue();
        assertThat(session.tracksType("minecraft:dirt")).isTrue();
        assertThat(session.tracksType("minecraft:gravel")).isFalse();
    }

    @Test
    void cooldownsExpireAtTheirDeadline() {
        session.setCooldown("minecraft:stone", 100, 200);

        assertThat(session.isOnCooldown("minecraft:stone", 299)).isTrue();
        assertThat(session.isOnCooldown("minecraft:stone", 300)).isFalse();
        assertThat(session.isOnCooldown("minecraft:dirt", 150)).isFalse();
    }

    @Test
    void expiredCooldownsAreRemoved() {
        session.setCooldown("minecraft:stone", 100, 200);
        session.setCooldown("minecraft:dirt", 100, 500);

        session.clearExpiredCooldowns(300);

        assertThat(session.hasCooldowns()).isTrue();
        assertThat(session.isOnCooldown("minecraft:stone", 300)).isFalse();
        assertThat(session.isOnCooldown("minecraft:dirt", 300)).isTrue();
    }

    @Test
    void failureMessagesAreRateLimited() {
        assertThat(session.failureMessageDue(100)).isTrue();
        session.markFailureMessageSent(100);
        assertThat(session.failureMessageDue(199)).isFalse();
        assertThat(session.failureMessageDue(200)).isTrue();
    }

    @Test
    void clearRemovesQueuedActiveAndCooldownState() {
        session.queue().add(new PlayerCraftingSession.PendingCraft(
                Items.STONE, "minecraft:stone", 1, 0, 0));
        session.activeJobs().add(new PlayerCraftingSession.ActiveCraft(
                new PlayerCraftingSession.PendingCraft(Items.DIRT, "minecraft:dirt", 1, 0, 0),
                new CompletableFuture<>()));
        session.setCooldown("minecraft:stone", 0, 200);

        session.clear();

        assertThat(session.hasWork()).isFalse();
        assertThat(session.hasCooldowns()).isFalse();
        assertThat(session.pendingAmount("minecraft:stone")).isZero();
    }
}
