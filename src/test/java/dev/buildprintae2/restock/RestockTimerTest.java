package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class RestockTimerTest {
    @Test
    void defaultIntervalRunsEveryTenTicks() {
        RestockTimer timer = new RestockTimer();

        for (int tick = 1; tick <= 9; tick++) {
            assertThat(timer.shouldRun(10)).as("tick %s", tick).isFalse();
        }
        assertThat(timer.shouldRun(10)).isTrue();
        assertThat(timer.shouldRun(10)).isFalse();
    }

    @Test
    void oneTickIntervalRunsEveryTick() {
        RestockTimer timer = new RestockTimer();

        assertThat(timer.shouldRun(1)).isTrue();
        assertThat(timer.shouldRun(1)).isTrue();
    }

    @Test
    void intervalChangesApplyToSubsequentTicks() {
        RestockTimer timer = new RestockTimer();

        for (int tick = 0; tick < 5; tick++) {
            assertThat(timer.shouldRun(10)).isFalse();
        }
        assertThat(timer.shouldRun(3)).isTrue();
        assertThat(timer.shouldRun(2)).isFalse();
        assertThat(timer.shouldRun(2)).isTrue();
        assertThat(timer.shouldRun(5)).isFalse();
    }

    @Test
    void rejectsNonPositiveIntervals() {
        RestockTimer timer = new RestockTimer();

        assertThatThrownBy(() -> timer.shouldRun(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 1");
        assertThatThrownBy(() -> timer.shouldRun(-1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 1");
    }
}
