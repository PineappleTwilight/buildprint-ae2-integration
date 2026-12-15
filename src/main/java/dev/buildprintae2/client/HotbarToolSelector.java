package dev.buildprintae2.client;

import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.IntPredicate;

import com.buildprint.api.BuildprintProtection;

import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Selects the fastest suitable tool without changing or rearranging the hotbar. */
final class HotbarToolSelector {
    private HotbarToolSelector() {
    }

    static OptionalInt select(Inventory inventory, BlockState state) {
        return select(inventory, state, BuildprintProtection::keeps);
    }

    static OptionalInt select(Inventory inventory, BlockState state, IntPredicate protectedSlots) {
        Objects.requireNonNull(inventory);
        Objects.requireNonNull(state);
        Objects.requireNonNull(protectedSlots);

        int bestSlot = -1;
        float bestSpeed = Float.NEGATIVE_INFINITY;
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (!isSuitable(inventory, state, slot, protectedSlots)) {
                continue;
            }

            ItemStack stack = inventory.getItem(slot);
            float speed = effectiveDestroySpeed(stack, state);
            if (!Float.isFinite(speed)) {
                continue;
            }
            if (bestSlot < 0 || speed > bestSpeed
                    || (Float.compare(speed, bestSpeed) == 0
                            && slot == inventory.selected && bestSlot != inventory.selected)) {
                bestSlot = slot;
                bestSpeed = speed;
            }
        }
        return bestSlot < 0 ? OptionalInt.empty() : OptionalInt.of(bestSlot);
    }

    static boolean isSuitable(Inventory inventory, BlockState state, int slot) {
        return isSuitable(inventory, state, slot, BuildprintProtection::keeps);
    }

    static boolean isSuitable(Inventory inventory, BlockState state, int slot,
            IntPredicate protectedSlots) {
        if (slot < 0 || slot >= Inventory.getSelectionSize() || protectedSlots.test(slot)) {
            return false;
        }
        ItemStack stack = inventory.getItem(slot);
        return !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
    }

    private static float effectiveDestroySpeed(ItemStack stack, BlockState state) {
        float speed = stack.getDestroySpeed(state);
        if (speed <= 1.0F || !Float.isFinite(speed)) {
            return speed;
        }

        MiningEfficiencyModifiers modifiers = new MiningEfficiencyModifiers();
        stack.forEachModifier(EquipmentSlotGroup.MAINHAND, (attribute, modifier) -> {
            if (Attributes.MINING_EFFICIENCY.equals(attribute)) {
                modifiers.accept(modifier);
            }
        });
        return speed + (float) modifiers.value();
    }

    private static final class MiningEfficiencyModifiers {
        private double added;
        private double multipliedBase;
        private double multipliedTotal = 1.0;

        private void accept(AttributeModifier modifier) {
            switch (modifier.operation()) {
                case ADD_VALUE -> added += modifier.amount();
                case ADD_MULTIPLIED_BASE -> multipliedBase += modifier.amount();
                case ADD_MULTIPLIED_TOTAL -> multipliedTotal *= 1.0 + modifier.amount();
            }
        }

        private double value() {
            double base = Attributes.MINING_EFFICIENCY.value().getDefaultValue();
            return (base + base * multipliedBase + added) * multipliedTotal;
        }
    }
}
