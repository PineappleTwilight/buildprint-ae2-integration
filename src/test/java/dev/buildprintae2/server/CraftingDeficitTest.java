package dev.buildprintae2.server;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CraftingDeficitTest {
    @Test
    void subtractsCarriedStockAndPendingSupply() {
        assertThat(CraftingDeficit.exact(100, 10, 20, 5)).isEqualTo(65);
    }

    @Test
    void automaticDeficitOnlySubtractsPendingOutput() {
        assertThat(CraftingDeficit.exact(64, 0, 0, 10)).isEqualTo(54);
    }

    @Test
    void neverReturnsANegativeDeficit() {
        assertThat(CraftingDeficit.exact(10, 20, 0, 0)).isZero();
        assertThat(CraftingDeficit.exact(10, 0, 0, 20)).isZero();
    }

    @Test
    void negativeSupplyCountsAsZero() {
        assertThat(CraftingDeficit.exact(10, -5, -5, -5)).isEqualTo(10);
    }

    @Test
    void nonPositiveRequestNeedsNothing() {
        assertThat(CraftingDeficit.exact(0, 0, 0, 0)).isZero();
        assertThat(CraftingDeficit.exact(-3, 0, 0, 0)).isZero();
    }

    @Test
    void saturatesInsteadOfOverflowing() {
        assertThat(CraftingDeficit.exact(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, 0)).isZero();
        assertThat(CraftingDeficit.exact(Long.MAX_VALUE, Long.MAX_VALUE, 10, 0)).isZero();
        assertThat(CraftingDeficit.exact(Long.MAX_VALUE, 0, 0, 0)).isEqualTo(Long.MAX_VALUE);
    }
}
