package dev.buildprintae2.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;

import org.junit.jupiter.api.Test;

class QueueCraftingRequestPayloadTest {
    @Test
    void roundTripsTargets() {
        QueueCraftingRequestPayload payload = new QueueCraftingRequestPayload(List.of(
                new CraftQueueTarget("minecraft:stone", 64),
                new CraftQueueTarget("minecraft:dirt", QueueCraftingRequestPayload.MAX_AMOUNT)));

        assertThat(decode(encode(payload))).isEqualTo(payload);
    }

    @Test
    void acceptsTheFullSixtyFourEntryBound() {
        List<CraftQueueTarget> targets = new ArrayList<>();
        for (int i = 0; i < QueueCraftingRequestPayload.MAX_ENTRIES; i++) {
            targets.add(new CraftQueueTarget("test:item_" + i, i + 1L));
        }

        assertThat(decode(encode(new QueueCraftingRequestPayload(targets))).targets()).hasSize(64);
    }

    @Test
    void copiesTheTargetList() {
        List<CraftQueueTarget> mutable = new ArrayList<>();
        mutable.add(new CraftQueueTarget("minecraft:stone", 1));
        QueueCraftingRequestPayload payload = new QueueCraftingRequestPayload(mutable);

        mutable.add(new CraftQueueTarget("minecraft:dirt", 1));

        assertThat(payload.targets()).hasSize(1);
    }

    @Test
    void rejectsAnEmptyRequest() {
        expectDecodeFailure(buffer -> buffer.writeVarInt(0));
    }

    @Test
    void rejectsMoreThanSixtyFourEntries() {
        expectDecodeFailure(buffer -> buffer.writeVarInt(QueueCraftingRequestPayload.MAX_ENTRIES + 1));
    }

    @Test
    void rejectsDuplicateItemIds() {
        expectDecodeFailure(buffer -> {
            buffer.writeVarInt(2);
            buffer.writeUtf("minecraft:stone", QueueCraftingRequestPayload.MAX_ITEM_ID_LENGTH);
            buffer.writeLong(1);
            buffer.writeUtf("minecraft:stone", QueueCraftingRequestPayload.MAX_ITEM_ID_LENGTH);
            buffer.writeLong(2);
        });
    }

    @Test
    void rejectsNonPositiveAmounts() {
        expectDecodeFailure(buffer -> target(buffer, "minecraft:stone", 0));
        expectDecodeFailure(buffer -> target(buffer, "minecraft:stone", -1));
    }

    @Test
    void rejectsAmountsAboveTheMaximum() {
        expectDecodeFailure(buffer -> target(
                buffer, "minecraft:stone", QueueCraftingRequestPayload.MAX_AMOUNT + 1));
    }

    @Test
    void rejectsItemIdsLongerThanTheBound() {
        expectDecodeFailure(buffer -> {
            buffer.writeVarInt(1);
            buffer.writeUtf("x".repeat(QueueCraftingRequestPayload.MAX_ITEM_ID_LENGTH + 1),
                    QueueCraftingRequestPayload.MAX_ITEM_ID_LENGTH + 1);
            buffer.writeLong(1);
        });
    }

    private static void target(RegistryFriendlyByteBuf buffer, String itemId, long amount) {
        buffer.writeVarInt(1);
        buffer.writeUtf(itemId, QueueCraftingRequestPayload.MAX_ITEM_ID_LENGTH);
        buffer.writeLong(amount);
    }

    private static void expectDecodeFailure(Consumer<RegistryFriendlyByteBuf> writer) {
        RegistryFriendlyByteBuf buffer = buffer();
        writer.accept(buffer);
        assertThatThrownBy(() -> QueueCraftingRequestPayload.STREAM_CODEC.decode(buffer))
                .isInstanceOf(DecoderException.class);
    }

    private static RegistryFriendlyByteBuf encode(QueueCraftingRequestPayload payload) {
        RegistryFriendlyByteBuf buffer = buffer();
        QueueCraftingRequestPayload.STREAM_CODEC.encode(buffer, payload);
        return buffer;
    }

    private static QueueCraftingRequestPayload decode(RegistryFriendlyByteBuf buffer) {
        return QueueCraftingRequestPayload.STREAM_CODEC.decode(buffer);
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(),
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
    }
}
