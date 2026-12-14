package dev.buildprintae2.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;

import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Per-player crafting state: pending output, in-flight work, queued requests and cooldowns. */
final class PlayerCraftingSession {
    private final UUID playerId;
    private final CraftingSessionManager manager;
    private final PlayerCraftingRequester requester;

    private ServerPlayer player;
    private WirelessConnection connection;

    private final Map<String, Long> cooldownUntil = new HashMap<>();
    private final ArrayDeque<PendingCraft> queue = new ArrayDeque<>();
    private final List<ActiveCraft> active = new ArrayList<>();
    private long lastFailureMessageTick = Long.MIN_VALUE;

    PlayerCraftingSession(UUID playerId, ServerPlayer player, CraftingSessionManager manager) {
        this.playerId = playerId;
        this.player = player;
        this.manager = manager;
        this.requester = new PlayerCraftingRequester(this);
    }

    UUID playerId() {
        return playerId;
    }

    ServerPlayer player() {
        return player;
    }

    void player(ServerPlayer player) {
        this.player = player;
    }

    WirelessConnection connection() {
        return connection;
    }

    void connection(WirelessConnection connection) {
        this.connection = connection;
    }

    CraftingSessionManager manager() {
        return manager;
    }

    PlayerCraftingRequester requester() {
        return requester;
    }

    List<ActiveCraft> activeJobs() {
        return active;
    }

    ArrayDeque<PendingCraft> queue() {
        return queue;
    }

    long pendingAmount(String itemId) {
        long pending = 0;
        for (PendingCraft entry : queue) {
            if (entry.itemId().equals(itemId)) {
                pending += entry.amount();
            }
        }
        for (ActiveCraft job : active) {
            if (job.itemId.equals(itemId)) {
                pending += job.amount;
            }
        }
        return pending;
    }

    boolean tracksType(String itemId) {
        for (PendingCraft entry : queue) {
            if (entry.itemId().equals(itemId)) {
                return true;
            }
        }
        for (ActiveCraft job : active) {
            if (job.itemId.equals(itemId)) {
                return true;
            }
        }
        return false;
    }

    int trackedTypeCount() {
        java.util.Set<String> types = new java.util.HashSet<>();
        for (PendingCraft entry : queue) {
            types.add(entry.itemId());
        }
        for (ActiveCraft job : active) {
            types.add(job.itemId);
        }
        return types.size();
    }

    boolean hasWork() {
        return !queue.isEmpty() || !active.isEmpty();
    }

    boolean hasCooldowns() {
        return !cooldownUntil.isEmpty();
    }

    boolean isOnCooldown(String itemId, long gameTime) {
        Long until = cooldownUntil.get(itemId);
        return until != null && gameTime < until;
    }

    void setCooldown(String itemId, long gameTime, int durationTicks) {
        cooldownUntil.put(itemId, gameTime + durationTicks);
    }

    void clearExpiredCooldowns(long gameTime) {
        cooldownUntil.values().removeIf(until -> until <= gameTime);
    }

    boolean failureMessageDue(long gameTime) {
        return lastFailureMessageTick == Long.MIN_VALUE
                || gameTime - lastFailureMessageTick >= 100;
    }

    void markFailureMessageSent(long gameTime) {
        lastFailureMessageTick = gameTime;
    }

    /** Clears all queued and in-flight work. Callers must also cancel any active jobs first. */
    void clearWork() {
        queue.clear();
        active.clear();
    }

    /** Clears all tracked state including cooldowns. Callers must also cancel any active jobs first. */
    void clear() {
        clearWork();
        cooldownUntil.clear();
    }

    /**
     * A queued craft request. {@code carriedAtEnqueue} and {@code meStockAtEnqueue} snapshot how many matching
     * items existed at enqueue time so the enqueue-time prediction can be revalidated when the job actually
     * starts, preventing over-crafting from stale deficits.
     */
    static final class PendingCraft {
        final Item item;
        final String itemId;
        long amount;
        final long carriedAtEnqueue;
        final long meStockAtEnqueue;

        PendingCraft(Item item, String itemId, long amount, long carriedAtEnqueue, long meStockAtEnqueue) {
            this.item = item;
            this.itemId = itemId;
            this.amount = amount;
            this.carriedAtEnqueue = carriedAtEnqueue;
            this.meStockAtEnqueue = meStockAtEnqueue;
        }

        public Item item() {
            return item;
        }

        public String itemId() {
            return itemId;
        }

        public long amount() {
            return amount;
        }
    }

    static final class ActiveCraft {
        final Item item;
        final String itemId;
        long amount;
        Future<ICraftingPlan> future;
        ICraftingLink link;

        ActiveCraft(PendingCraft request, Future<ICraftingPlan> future) {
            this.item = request.item;
            this.itemId = request.itemId;
            this.amount = request.amount;
            this.future = future;
        }
    }
}
