package dev.buildprintae2.server;

/** Exact remaining crafting deficit after every known source of supply. */
final class CraftingDeficit {
    private CraftingDeficit() {
    }

    /**
     * Returns how many items still have to be crafted when {@code carried}, {@code stock} and {@code pending}
     * already supply part of the {@code requested} amount. Negative supply values count as zero and the result
     * never overflows.
     */
    static long exact(long requested, long carried, long stock, long pending) {
        if (requested <= 0) {
            return 0;
        }
        long supplied = saturatingSum(Math.max(0, carried), Math.max(0, stock), Math.max(0, pending));
        return Math.max(0, requested - Math.min(requested, supplied));
    }

    private static long saturatingSum(long first, long second, long third) {
        long sum = first + second;
        if (sum < 0) {
            return Long.MAX_VALUE;
        }
        sum += third;
        return sum < 0 ? Long.MAX_VALUE : sum;
    }
}
