package dev.buildprintae2.client;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.buildprintae2.restock.TickFailureLog;

/** Drives one ordinary survival-mining target at a time. */
final class PrinterAutoBreakController {
    private static final Logger LOGGER = LoggerFactory.getLogger(PrinterAutoBreakController.class);
    private static final AutoBreakInteraction PRODUCTION_INTERACTION = new BuildPrintAutoBreakInteraction();
    private static final PrinterAutoBreakController PRODUCTION = new PrinterAutoBreakController();
    private static final TickFailureLog FAILURE_LOG = new TickFailureLog();

    private static long clientTick;
    private static final int SCAN_INTERVAL_TICKS = 5;
    private static final int CONFIRMATION_TICKS = 20;
    private static final int FAILURE_DELAY_TICKS = 20;
    private static final int MAX_FAILURE_DELAY_TICKS = 200;
    private static final int MAX_RETRY_ENTRIES = 64;

    private final Map<RetryKey, RetryState> retries = new LinkedHashMap<>();

    private PreparedAutoBreakTarget active;
    private int previousSlot = -1;
    private int autoSelectedSlot = -1;
    private boolean miningOwned;
    private long awaitingConfirmationSince = -1;
    private long nextScanTick;

    static void onClientTick(ClientTickEvent.Post event) {
        long tick = clientTick++;
        try {
            PRODUCTION.tick(tick, PRODUCTION_INTERACTION);
        } catch (RuntimeException exception) {
            try {
                PRODUCTION.reset(PRODUCTION_INTERACTION);
            } catch (RuntimeException resetException) {
                exception.addSuppressed(resetException);
            }
            if (FAILURE_LOG.shouldLog(tick)) {
                LOGGER.warn("Aborted printer auto-break after an unexpected failure", exception);
            }
        }
    }

    void reset(AutoBreakInteraction interaction) {
        try {
            cancelActive(interaction);
        } finally {
            active = null;
            previousSlot = -1;
            autoSelectedSlot = -1;
            miningOwned = false;
            awaitingConfirmationSince = -1;
            retries.clear();
            nextScanTick = 0;
        }
    }

    void tick(long tick, AutoBreakInteraction interaction) {
        if (!interaction.canRun()) {
            cancelActive(interaction);
            retries.clear();
            nextScanTick = 0;
            return;
        }

        if (awaitingConfirmationSince >= 0 && active == null) {
            awaitingConfirmationSince = -1;
        }
        if (awaitingConfirmationSince >= 0) {
            if (interaction.currentState(active.target().position()).equals(active.actualState())) {
                registerFailure(active, tick);
                cancelActive(interaction);
                nextScanTick = tick + SCAN_INTERVAL_TICKS;
                return;
            }
            if (tick - awaitingConfirmationSince < CONFIRMATION_TICKS) {
                return;
            }
            retries.remove(RetryKey.from(active));
            cancelActive(interaction);
            nextScanTick = tick;
        }

        if (active != null) {
            Optional<PreparedAutoBreakTarget> prepared = interaction.prepare(
                    active.target(), active.toolSlot());
            if (prepared.isPresent()
                    && prepared.get().target().equals(active.target())
                    && prepared.get().actualState().equals(active.actualState())) {
                mine(tick, interaction, prepared.get());
                return;
            }
            if (!interaction.currentState(active.target().position()).equals(active.actualState())) {
                retries.remove(RetryKey.from(active));
            }
            cancelActive(interaction);
            nextScanTick = tick + SCAN_INTERVAL_TICKS;
            return;
        }

        if (tick < nextScanTick) {
            return;
        }
        for (AutoBreakTarget target : interaction.candidates()) {
            Optional<PreparedAutoBreakTarget> prepared = interaction.prepare(target, -1);
            if (prepared.isEmpty() || isOnCooldown(prepared.get(), tick)) {
                continue;
            }
            previousSlot = interaction.selectedSlot();
            active = prepared.get();
            mine(tick, interaction, prepared.get());
            break;
        }
        nextScanTick = tick + SCAN_INTERVAL_TICKS;
    }

    private void mine(long tick, AutoBreakInteraction interaction, PreparedAutoBreakTarget prepared) {
        active = prepared;
        if (interaction.selectedSlot() != prepared.toolSlot()) {
            interaction.selectSlot(prepared.toolSlot());
        }
        autoSelectedSlot = prepared.toolSlot();
        AutoBreakInteraction.MineResult result = interaction.mine(prepared);
        switch (result) {
            case IN_PROGRESS -> miningOwned = true;
            case BROKEN -> {
                miningOwned = false;
                awaitingConfirmationSince = tick;
            }
            case REJECTED -> {
                registerFailure(prepared, tick);
                cancelActive(interaction);
                nextScanTick = tick + SCAN_INTERVAL_TICKS;
            }
        }
    }

    private boolean isOnCooldown(PreparedAutoBreakTarget prepared, long tick) {
        RetryState state = retries.get(RetryKey.from(prepared));
        return state != null && tick < state.retryUntil();
    }

    private void registerFailure(PreparedAutoBreakTarget prepared, long tick) {
        RetryKey key = RetryKey.from(prepared);
        RetryState previous = retries.remove(key);
        int failures = previous == null ? 1 : previous.failures() + 1;
        long delay = Math.min(MAX_FAILURE_DELAY_TICKS, (long) failures * FAILURE_DELAY_TICKS);
        retries.put(key, new RetryState(failures, tick + delay));
        while (retries.size() > MAX_RETRY_ENTRIES) {
            Iterator<RetryKey> iterator = retries.keySet().iterator();
            iterator.next();
            iterator.remove();
        }
    }

    private void cancelActive(AutoBreakInteraction interaction) {
        if (active == null) {
            previousSlot = -1;
            autoSelectedSlot = -1;
            miningOwned = false;
            awaitingConfirmationSince = -1;
            return;
        }
        if (miningOwned) {
            interaction.stopMining();
        }
        if (previousSlot >= 0 && autoSelectedSlot >= 0
                && interaction.selectedSlot() == autoSelectedSlot) {
            interaction.selectSlot(previousSlot);
        }
        active = null;
        previousSlot = -1;
        autoSelectedSlot = -1;
        miningOwned = false;
        awaitingConfirmationSince = -1;
    }

    private record RetryKey(int placementId, int placementVersion, BlockPos position,
            BlockState expectedState, BlockState actualState) {
        private static RetryKey from(PreparedAutoBreakTarget prepared) {
            return new RetryKey(prepared.target().placementId(), prepared.target().placementVersion(),
                    prepared.target().position(), prepared.target().expectedState(), prepared.actualState());
        }
    }

    private record RetryState(int failures, long retryUntil) {
    }
}
