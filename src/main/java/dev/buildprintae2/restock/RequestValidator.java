package dev.buildprintae2.restock;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

/** Validates untrusted restock requests independently of the network implementation. */
public final class RequestValidator {
    public static final int MAX_ENTRIES = 16;

    private RequestValidator() {
    }

    public static boolean isValid(List<RestockTarget> request, ToIntFunction<String> maxStackSizes) {
        if (request == null || request.isEmpty() || request.size() > MAX_ENTRIES) {
            return false;
        }

        Set<String> itemIds = new HashSet<>();
        for (RestockTarget target : request) {
            if (target == null || target.itemId() == null || target.itemId().isBlank()
                    || target.targetCount() <= 0 || !itemIds.add(target.itemId())) {
                return false;
            }

            int maxStackSize = maxStackSizes.applyAsInt(target.itemId());
            if (maxStackSize <= 0 || target.targetCount() > maxStackSize) {
                return false;
            }
        }
        return true;
    }
}
