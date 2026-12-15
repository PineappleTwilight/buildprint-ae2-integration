package dev.buildprintae2.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import dev.buildprintae2.restock.RestockTimer;

/**
 * The restock gates run before the timer is consumed, so a player who cannot build does not walk the
 * timer through its next slot while doing nothing, and spectators never restock.
 */
class BuildPrintRestockControllerTest {
    private static final int INTERVAL_TICKS = 3;

    private static BuildPrintRestockController.RestockGate gate(
            boolean playerPresent, boolean levelPresent, boolean spectator, boolean creative, boolean building) {
        return BuildPrintRestockController.RestockGate.of(
                playerPresent, levelPresent, spectator, creative, building);
    }

    @Test
    void aClosedGateDoesNotConsumeTheTimer() {
        RestockTimer timer = new RestockTimer();
        BuildPrintRestockController.RestockGate closed = gate(true, true, false, false, false);

        // Every rejected tick is rejected, and none of them consumes a timer slot.
        for (int tick = 0; tick < INTERVAL_TICKS * 2; tick++) {
            assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, closed)).isFalse();
        }

        // The timer still needs a full interval now that the gate is open.
        BuildPrintRestockController.RestockGate open = gate(true, true, false, false, true);
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isFalse();
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isFalse();
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isTrue();
    }

    @Test
    void anOpenGateConsumesTheTimerNormally() {
        RestockTimer timer = new RestockTimer();
        BuildPrintRestockController.RestockGate open = gate(true, true, false, false, true);

        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isFalse();
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isFalse();
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isTrue();
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isFalse();
    }

    @Test
    void aSpectatorPlayerIsExcludedFromRestocking() {
        assertThat(gate(true, true, true, false, true).allowsRestocking()).isFalse();
        assertThat(gate(true, true, false, false, true).allowsRestocking()).isTrue();
    }

    @Test
    void aCreativePlayerWithoutBuildingRightsIsExcluded() {
        assertThat(gate(true, true, false, true, true).allowsRestocking()).isFalse();
        assertThat(gate(true, true, false, false, false).allowsRestocking()).isFalse();
    }

    @Test
    void aMissingPlayerOrLevelIsExcluded() {
        assertThat(gate(false, true, false, false, true).allowsRestocking()).isFalse();
        assertThat(gate(true, false, false, false, true).allowsRestocking()).isFalse();
        assertThat(gate(false, false, false, false, true).allowsRestocking()).isFalse();
    }

    @Test
    void everyGateMustPassBeforeATimerSlotIsConsumed() {
        RestockTimer timer = new RestockTimer();
        BuildPrintRestockController.RestockGate spectator = gate(true, true, true, false, true);
        BuildPrintRestockController.RestockGate open = gate(true, true, false, false, true);

        // One open tick starts the three-tick interval.
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isFalse();

        // Closed ticks are rejected without consuming a slot, so the interval does not advance.
        for (int tick = 0; tick < INTERVAL_TICKS * 2; tick++) {
            assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, spectator)).isFalse();
        }

        // The interval still needs the remaining two open ticks before it fires.
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isFalse();
        assertThat(BuildPrintRestockController.shouldRestockNow(timer, INTERVAL_TICKS, open)).isTrue();
    }
}