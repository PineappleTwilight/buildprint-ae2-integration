package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** A contained controller failure must be logged at most once per interval per controller. */
class TickFailureLogTest {
    @Test
    void onlyTheFirstFailureInAnIntervalIsLogged() {
        TickFailureLog log = new TickFailureLog();

        assertThat(log.shouldLog(100L)).isTrue();
        assertThat(log.shouldLog(101L)).isFalse();
        assertThat(log.shouldLog(299L)).isFalse();
    }

    @Test
    void aLaterIntervalReportsOneFailureAgain() {
        TickFailureLog log = new TickFailureLog();

        assertThat(log.shouldLog(100L)).isTrue();
        assertThat(log.shouldLog(300L)).isTrue();
        assertThat(log.shouldLog(499L)).isFalse();
        assertThat(log.shouldLog(500L)).isTrue();
    }

    @Test
    void aResumableFailureReturnsToTheCurrentGameTime() {
        TickFailureLog log = new TickFailureLog();

        assertThat(log.shouldLog(5_000L)).isTrue();
        log.reset();
        assertThat(log.shouldLog(5_100L)).isTrue();
    }

    @Test
    void anExplicitIntervalIsHonoured() {
        TickFailureLog log = new TickFailureLog(20L);

        assertThat(log.shouldLog(0L)).isTrue();
        assertThat(log.shouldLog(19L)).isFalse();
        assertThat(log.shouldLog(20L)).isTrue();
    }

    @Test
    void anIntervalBelowOneTickIsRejected() {
        assertThatThrownBy(() -> new TickFailureLog(0L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 1 tick");
        assertThat(new TickFailureLog().shouldLog(0L)).isTrue();
    }
}