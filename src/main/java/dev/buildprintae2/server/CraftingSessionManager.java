package dev.buildprintae2.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.stacks.AEItemKey;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.buildprintae2.network.CraftQueueTarget;
import dev.buildprintae2.network.QueueCraftingRequestPayload;

/**
 * Owns the per-player crafting sessions and drives their AE2 calculations and submissions.
 *
 * <p>Work is only ever advanced from {@link #tick(long, Function)} on the server thread. Calculations run
 * asynchronously in AE2's crafting pool and are polled without blocking. A session keeps at most
 * {@value #ACTIVE_LIMIT} calculations or submitted jobs active and {@value #DISTINCT_TYPE_LIMIT} distinct item types
 * across its active work and FIFO.
 */
public final class CraftingSessionManager {
    static final int ACTIVE_LIMIT = 16;
    static final int DISTINCT_TYPE_LIMIT = 64;
    static final int FAILURE_COOLDOWN_TICKS = 200;
    private static final int FAILURE_MESSAGE_INTERVAL_TICKS = 100;

    private static final Logger LOGGER = LoggerFactory.getLogger(CraftingSessionManager.class);

    private final TerminalFinder terminalFinder;
    private final BooleanSupplier enabled;
    private final CraftingEnvironment environment;
    private final Map<UUID, PlayerCraftingSession> sessions = new HashMap<>();

    CraftingSessionManager(TerminalFinder terminalFinder, BooleanSupplier enabled) {
        this(terminalFinder, enabled, new Ae2CraftingEnvironment());
    }

    CraftingSessionManager(TerminalFinder terminalFinder, BooleanSupplier enabled, CraftingEnvironment environment) {
        this.terminalFinder = terminalFinder;
        this.enabled = enabled;
        this.environment = environment;
    }

    /** How many items of {@code itemId} are queued or in flight for the player. */
    public long pendingAmount(UUID playerId, String itemId) {
        PlayerCraftingSession session = sessions.get(playerId);
        return session == null ? 0 : session.pendingAmount(itemId);
    }

    /** Package-private test hook: the current session for a player, or {@code null}. */
    PlayerCraftingSession session(UUID playerId) {
        return sessions.get(playerId);
    }

    /**
     * Requests a craft for the remaining automatic deficit. The manager subtracts work that is already pending,
     * so repeated restock intervals cannot start duplicate jobs.
     */
    void requestAutomaticCraft(Player player, WirelessConnection connection,
            Item item, String itemId, long amount) {
        if (!enabled.getAsBoolean() || !(player instanceof ServerPlayer serverPlayer)
                || item == null || itemId == null || amount <= 0 || !(item instanceof BlockItem)) {
            return;
        }
        if (connection == null || !environment.isConnected(connection)) {
            return;
        }

        PlayerCraftingSession session = sessionFor(serverPlayer, connection);
        long gameTime = gameTime(serverPlayer);
        if (session.isOnCooldown(itemId, gameTime)) {
            return;
        }

        long pending = session.pendingAmount(itemId);
        long exact = CraftingDeficit.exact(amount, 0, environment.stock(connection, item), pending);
        if (exact <= 0) {
            return;
        }
        if (!environment.isCraftable(connection, item)) {
            return;
        }
        enqueue(session, item, itemId, exact);
    }

    /**
     * Queues the exact manual deficit for each editor request. Supply that is already carried, stored, or pending is
     * subtracted before anything is queued.
     */
    ManualQueueResult requestManualCraft(ServerPlayer player, List<CraftQueueTarget> targets) {
        if (player == null || targets == null || targets.isEmpty()) {
            return ManualQueueResult.EMPTY;
        }
        if (!enabled.getAsBoolean()) {
            return new ManualQueueResult(0, 0, targets.size(), 0);
        }

        Optional<WirelessConnection> found = terminalFinder.find(player);
        if (found.isEmpty() || !environment.isConnected(found.get())) {
            return new ManualQueueResult(0, 0, targets.size(), 0);
        }
        WirelessConnection connection = found.get();
        PlayerCraftingSession session = sessionFor(player, connection);
        long gameTime = gameTime(player);

        int queued = 0;
        int alreadyAvailable = 0;
        int unsupported = 0;
        int overflow = 0;
        for (CraftQueueTarget target : targets) {
            Item item = itemForId(target.itemId());
            if (item == null || !(item instanceof BlockItem)
                    || target.amount() < 1 || target.amount() > QueueCraftingRequestPayload.MAX_AMOUNT) {
                unsupported++;
                continue;
            }
            if (session.isOnCooldown(target.itemId(), gameTime)) {
                overflow++;
                continue;
            }

            long exact = CraftingDeficit.exact(
                    target.amount(),
                    environment.carried(player, item),
                    environment.stock(connection, item),
                    session.pendingAmount(target.itemId()));
            if (exact <= 0) {
                alreadyAvailable++;
                continue;
            }
            if (!environment.isCraftable(connection, item)) {
                unsupported++;
                continue;
            }
            if (!session.tracksType(target.itemId())
                    && session.trackedTypeCount() >= DISTINCT_TYPE_LIMIT) {
                overflow++;
                continue;
            }
            enqueue(session, item, target.itemId(), exact);
            queued++;
        }
        return new ManualQueueResult(queued, alreadyAvailable, unsupported, overflow);
    }

    /** Advances every session: revalidates the terminal, polls calculations, then fills free active slots. */
    public void tick(long gameTime, Function<UUID, ServerPlayer> players) {
        if (!enabled.getAsBoolean()) {
            cancelAll("autocraftMissingBlocks was disabled");
            return;
        }

        Iterator<Map.Entry<UUID, PlayerCraftingSession>> iterator = sessions.entrySet().iterator();
        while (iterator.hasNext()) {
            PlayerCraftingSession session = iterator.next().getValue();
            ServerPlayer player = players.apply(session.playerId());
            if (player == null) {
                cancel(session, "the player left");
                iterator.remove();
                continue;
            }
            session.player(player);
            session.clearExpiredCooldowns(gameTime);

            Optional<WirelessConnection> found = terminalFinder.find(player);
            if (found.isEmpty() || !environment.isConnected(found.get())) {
                cancel(session, "the wireless terminal disconnected");
                iterator.remove();
                continue;
            }
            session.connection(found.get());

            try {
                pollActive(session, gameTime);
                startQueued(session, gameTime);
            } catch (RuntimeException exception) {
                LOGGER.warn("Failed to advance crafting work for {}", session.playerId(), exception);
            }

            if (!session.hasWork() && !session.hasCooldowns()) {
                iterator.remove();
            }
        }
    }

    private void pollActive(PlayerCraftingSession session, long gameTime) {
        for (PlayerCraftingSession.ActiveCraft job : new ArrayList<>(session.activeJobs())) {
            Future<ICraftingPlan> future = job.future;
            if (future == null || !future.isDone()) {
                continue;
            }

            ICraftingPlan plan;
            try {
                plan = future.get();
            } catch (CancellationException exception) {
                session.activeJobs().remove(job);
                continue;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException exception) {
                session.activeJobs().remove(job);
                fail(session, job.itemId, gameTime, "planning failed", exception.getCause());
                continue;
            }

            if (plan == null || plan.simulation() || !plan.missingItems().isEmpty()) {
                session.activeJobs().remove(job);
                fail(session, job.itemId, gameTime, "missing ingredients", null);
                continue;
            }

            ICraftingSubmitResult result = environment.submit(session.connection(), plan, session.requester());
            if (result == null || !result.successful()) {
                session.activeJobs().remove(job);
                String detail = result == null || result.errorCode() == null
                        ? "no crafting CPU accepted the job"
                        : result.errorCode().toString();
                fail(session, job.itemId, gameTime, detail, null);
                continue;
            }
            if (result.link() == null) {
                session.activeJobs().remove(job);
                fail(session, job.itemId, gameTime, "the crafting job returned no link", null);
                continue;
            }
            job.future = null;
            job.link = result.link();
        }
    }

    private void startQueued(PlayerCraftingSession session, long gameTime) {
        if (session.activeJobs().size() >= ACTIVE_LIMIT || session.queue().isEmpty()) {
            return;
        }

        // Inspect a stable snapshot so cooled entries remain queued without being revisited this tick.
        List<PlayerCraftingSession.PendingCraft> queued = new ArrayList<>(session.queue());
        for (PlayerCraftingSession.PendingCraft request : queued) {
            if (session.activeJobs().size() >= ACTIVE_LIMIT) {
                break;
            }
            if (session.isOnCooldown(request.itemId(), gameTime)) {
                continue;
            }

            session.queue().remove(request);
            if (!environment.isCraftable(session.connection(), request.item())) {
                fail(session, request.itemId(), gameTime, "no crafting pattern", null);
                continue;
            }

            long supplyNow = environment.carried(session.player(), request.item())
                    + environment.stock(session.connection(), request.item());
            long supplyThen = request.carriedAtEnqueue + request.meStockAtEnqueue;
            long reduction = Math.max(0, supplyNow - supplyThen);
            request.amount = CraftingDeficit.exact(request.amount(), 0, reduction, 0);
            if (request.amount() <= 0) {
                continue;
            }

            Future<ICraftingPlan> future = environment.begin(
                    session.player(), session.connection(), session.requester(), request.item(), request.amount());
            if (future == null) {
                fail(session, request.itemId(), gameTime, "the crafting calculation did not start", null);
                continue;
            }
            session.activeJobs().add(new PlayerCraftingSession.ActiveCraft(request, future));
        }
    }

    private void enqueue(PlayerCraftingSession session, Item item, String itemId, long amount) {
        if (amount <= 0) {
            return;
        }
        if (!session.tracksType(itemId) && session.trackedTypeCount() >= DISTINCT_TYPE_LIMIT) {
            return;
        }
        long carried = environment.carried(session.player(), item);
        long stock = environment.stock(session.connection(), item);
        session.queue().addLast(new PlayerCraftingSession.PendingCraft(item, itemId, amount, carried, stock));
    }

    private void fail(PlayerCraftingSession session, String itemId, long gameTime, String reason,
            Throwable cause) {
        session.setCooldown(itemId, gameTime, FAILURE_COOLDOWN_TICKS);
        if (cause != null) {
            LOGGER.debug("Crafting {} failed for {}: {}", itemId, session.playerId(), reason, cause);
        } else {
            LOGGER.debug("Crafting {} failed for {}: {}", itemId, session.playerId(), reason);
        }
        if (session.failureMessageDue(gameTime) && session.player() != null) {
            session.markFailureMessageSent(gameTime);
            session.player().sendSystemMessage(Component.literal(
                    "Could not craft " + itemId + " (" + reason + "); retrying in "
                            + (FAILURE_COOLDOWN_TICKS / 20) + " seconds"));
        }
    }

    /** Reduces pending supply as final output is actually inserted into ME storage. */
    void onCraftedItemsInserted(PlayerCraftingSession session, ICraftingLink link, AEItemKey key, long inserted) {
        if (session == null || link == null || key == null || inserted <= 0) {
            return;
        }
        String itemId = BuiltInRegistries.ITEM.getKey(key.getItem()).toString();
        for (PlayerCraftingSession.ActiveCraft job : session.activeJobs()) {
            if (job.link == link && job.itemId.equals(itemId)) {
                job.amount = Math.max(0, job.amount - inserted);
            }
        }
    }

    /** Called by the requester when AE2 completes or cancels a link. */
    void onJobStateChange(PlayerCraftingSession session, ICraftingLink link) {
        if (session == null || link == null) {
            return;
        }
        session.activeJobs().removeIf(job -> job.link == link);
    }

    void onPlayerLoggedOut(UUID playerId) {
        PlayerCraftingSession session = sessions.remove(playerId);
        if (session != null) {
            cancel(session, "the player logged out");
        }
    }

    void onServerStopping() {
        cancelAll("the server stopped");
    }

    private void cancelAll(String reason) {
        for (PlayerCraftingSession session : new ArrayList<>(sessions.values())) {
            cancel(session, reason);
        }
        sessions.clear();
    }

    private void cancel(PlayerCraftingSession session, String reason) {
        LOGGER.debug("Cancelling crafting work for {}: {}", session.playerId(), reason);
        for (PlayerCraftingSession.ActiveCraft job : new ArrayList<>(session.activeJobs())) {
            if (job.future != null) {
                job.future.cancel(true);
            }
            if (job.link != null) {
                try {
                    job.link.cancel();
                } catch (RuntimeException exception) {
                    LOGGER.debug("Failed to cancel a crafting link for {}", session.playerId(), exception);
                }
            }
        }
        session.clear();
    }

    private PlayerCraftingSession sessionFor(ServerPlayer player, WirelessConnection connection) {
        PlayerCraftingSession session = sessions.computeIfAbsent(
                player.getUUID(), id -> new PlayerCraftingSession(id, player, this));
        session.player(player);
        session.connection(connection);
        return session;
    }

    private static long gameTime(ServerPlayer player) {
        return player.level() == null ? 0 : player.level().getGameTime();
    }

    private static Item itemForId(String itemId) {
        if (itemId == null) {
            return null;
        }
        ResourceLocation location = ResourceLocation.tryParse(itemId);
        if (location == null) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(location);
        return item == Items.AIR ? null : item;
    }

    /** Outcome of a manual queue request, used to report rejected entries. */
    record ManualQueueResult(int queued, int alreadyAvailable, int unsupported, int overflow) {
        static final ManualQueueResult EMPTY = new ManualQueueResult(0, 0, 0, 0);

        int rejected() {
            return alreadyAvailable + unsupported + overflow;
        }
    }
}
