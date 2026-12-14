package dev.buildprintae2.network;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.netty.handler.codec.DecoderException;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import dev.buildprintae2.BuildPrintAe2Integration;

/** A bounded server-bound list of manually queued crafting requests from the BuildPrint editor. */
public record QueueCraftingRequestPayload(List<CraftQueueTarget> targets) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 64;
    public static final int MAX_ITEM_ID_LENGTH = 256;
    public static final long MAX_AMOUNT = 1_000_000L;

    public static final CustomPacketPayload.Type<QueueCraftingRequestPayload> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(BuildPrintAe2Integration.MOD_ID, "queue_crafting"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QueueCraftingRequestPayload> STREAM_CODEC = StreamCodec.ofMember(
            QueueCraftingRequestPayload::write, QueueCraftingRequestPayload::decode);

    public QueueCraftingRequestPayload {
        targets = List.copyOf(targets);
    }

    @Override
    public CustomPacketPayload.Type<QueueCraftingRequestPayload> type() {
        return TYPE;
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(targets.size());
        for (CraftQueueTarget target : targets) {
            buffer.writeUtf(target.itemId(), MAX_ITEM_ID_LENGTH);
            buffer.writeLong(target.amount());
        }
    }

    private static QueueCraftingRequestPayload decode(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 1 || count > MAX_ENTRIES) {
            throw new DecoderException("Queue-crafting request must contain 1 to " + MAX_ENTRIES + " entries; got " + count);
        }

        List<CraftQueueTarget> targets = new ArrayList<>(count);
        Set<String> seen = new HashSet<>(count);
        for (int i = 0; i < count; i++) {
            String itemId = buffer.readUtf(MAX_ITEM_ID_LENGTH);
            long amount = buffer.readLong();
            if (amount < 1 || amount > MAX_AMOUNT) {
                throw new DecoderException("Queue-crafting amount out of bounds for " + itemId + ": " + amount);
            }
            if (!seen.add(itemId)) {
                throw new DecoderException("Queue-crafting request contains a duplicate item id: " + itemId);
            }
            targets.add(new CraftQueueTarget(itemId, amount));
        }
        return new QueueCraftingRequestPayload(targets);
    }
}
