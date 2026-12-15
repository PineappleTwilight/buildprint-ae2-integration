package dev.buildprintae2.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** An exact, bounded destination plan for one requested item stack. */
final class InventoryTopUpPlan {
    private static final int ORDINARY_INVENTORY_SLOTS = 36;

    private final ItemStack requestedStack;
    private final int deficit;
    private final List<SlotDeposit> deposits;
    private final int extractLimit;

    private InventoryTopUpPlan(ItemStack requestedStack, int deficit, List<SlotDeposit> deposits) {
        this.requestedStack = requestedStack;
        this.deficit = deficit;
        this.deposits = Collections.unmodifiableList(deposits);
        this.extractLimit = deposits.stream().mapToInt(SlotDeposit::count).sum();
    }

    static InventoryTopUpPlan create(Inventory inventory, ItemStack requestedStack, int targetCount) {
        ItemStack template = requestedStack.copyWithCount(1);
        int existing = countMatchingOrdinarySlots(inventory, requestedStack);

        int deficit = Math.max(0, targetCount - existing);
        int remaining = deficit;
        List<SlotDeposit> deposits = new ArrayList<>();

        for (int slot = 0; slot < ORDINARY_INVENTORY_SLOTS && remaining > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(template, stack)
                    && stack.getCount() < stack.getMaxStackSize()) {
                int count = Math.min(remaining, stack.getMaxStackSize() - stack.getCount());
                deposits.add(new SlotDeposit(slot, count));
                remaining -= count;
            }
        }

        for (int slot = 0; slot < ORDINARY_INVENTORY_SLOTS && remaining > 0; slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                int count = Math.min(remaining, template.getMaxStackSize());
                deposits.add(new SlotDeposit(slot, count));
                remaining -= count;
            }
        }

        return new InventoryTopUpPlan(template, deficit, deposits);
    }

    static int countMatchingOrdinarySlots(Inventory inventory, ItemStack requestedStack) {
        if (inventory == null || requestedStack == null || requestedStack.isEmpty()) {
            return 0;
        }
        ItemStack template = requestedStack.copyWithCount(1);
        int existing = 0;
        for (int slot = 0; slot < ORDINARY_INVENTORY_SLOTS; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(template, stack)) {
                existing += stack.getCount();
            }
        }
        return existing;
    }

    int deficit() {
        return deficit;
    }

    int extractLimit() {
        return extractLimit;
    }

    List<SlotDeposit> deposits() {
        return deposits;
    }

    void apply(Inventory inventory, ItemStack extractedStack, int extractedCount) {
        if (extractedCount < 0 || extractedCount > extractLimit) {
            throw new IllegalArgumentException("Extracted count is outside the reserved plan");
        }
        if (extractedCount > 0 && !ItemStack.isSameItemSameComponents(requestedStack, extractedStack)) {
            throw new IllegalArgumentException("Extracted stack differs from the reserved stack");
        }

        int remaining = extractedCount;
        for (SlotDeposit deposit : deposits) {
            if (remaining == 0) {
                break;
            }

            int count = Math.min(remaining, deposit.count());
            ItemStack current = inventory.getItem(deposit.slot());
            if (current.isEmpty()) {
                inventory.setItem(deposit.slot(), extractedStack.copyWithCount(count));
            } else if (ItemStack.isSameItemSameComponents(requestedStack, current)
                    && current.getCount() + count <= current.getMaxStackSize()) {
                current.grow(count);
            } else {
                throw new IllegalStateException("Reserved inventory slot changed before extraction completed");
            }
            remaining -= count;
        }

        if (remaining != 0) {
            throw new IllegalStateException("Destination plan could not accept every extracted item");
        }
        if (extractedCount > 0) {
            inventory.setChanged();
        }
    }
}
