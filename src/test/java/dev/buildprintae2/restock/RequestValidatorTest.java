package dev.buildprintae2.restock;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

class RequestValidatorTest {
    private static final ToIntFunction<String> STACK_SIZES = itemId -> itemId.endsWith("bucket") ? 1 : 64;

    @Test
    void acceptsBoundedUniqueTargets() {
        List<RestockTarget> request = List.of(
                new RestockTarget("minecraft:stone", 64),
                new RestockTarget("minecraft:water_bucket", 1));

        assertThat(RequestValidator.isValid(request, STACK_SIZES)).isTrue();
    }

    @Test
    void rejectsEmptyAndOversizedRequests() {
        assertThat(RequestValidator.isValid(List.of(), STACK_SIZES)).isFalse();

        List<RestockTarget> tooMany = new ArrayList<>();
        for (int i = 0; i < 17; i++) {
            tooMany.add(new RestockTarget("test:item_" + i, 1));
        }
        assertThat(RequestValidator.isValid(tooMany, STACK_SIZES)).isFalse();
    }

    @Test
    void rejectsDuplicateItemIds() {
        List<RestockTarget> request = List.of(
                new RestockTarget("minecraft:stone", 32),
                new RestockTarget("minecraft:stone", 64));

        assertThat(RequestValidator.isValid(request, STACK_SIZES)).isFalse();
    }

    @Test
    void rejectsNonPositiveAndAboveStackSizeTargets() {
        assertThat(RequestValidator.isValid(
                List.of(new RestockTarget("minecraft:stone", 0)), STACK_SIZES)).isFalse();
        assertThat(RequestValidator.isValid(
                List.of(new RestockTarget("minecraft:stone", 65)), STACK_SIZES)).isFalse();
        assertThat(RequestValidator.isValid(
                List.of(new RestockTarget("minecraft:water_bucket", 2)), STACK_SIZES)).isFalse();
    }

    @Test
    void rejectsBlankIdsAndUnknownItems() {
        ToIntFunction<String> noItems = itemId -> 0;

        assertThat(RequestValidator.isValid(
                List.of(new RestockTarget(" ", 1)), STACK_SIZES)).isFalse();
        assertThat(RequestValidator.isValid(
                List.of(new RestockTarget("test:missing", 1)), noItems)).isFalse();
    }
}
