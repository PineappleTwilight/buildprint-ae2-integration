package dev.buildprintae2.network;

import java.util.ArrayList;
import java.util.List;

import io.netty.handler.codec.DecoderException;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import dev.buildprintae2.BuildPrintAe2Integration;
import dev.buildprintae2.restock.RequestValidator;
import dev.buildprintae2.restock.RestockTarget;

/** A bounded server-bound list of desired inventory totals. */
public record RestockRequestPayload(List<RestockTarget> targets) implements CustomPacketPayload {
    private static final int MAX_ITEM_ID_LENGTH = 256;

    public static final CustomPacketPayload.Type<RestockRequestPayload> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(BuildPrintAe2Integration.MOD_ID, "restock"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RestockRequestPayload> STREAM_CODEC = StreamCodec.ofMember(
            RestockRequestPayload::write, RestockRequestPayload::decode);

    public RestockRequestPayload {
        targets = List.copyOf(targets);
    }

    @Override
    public CustomPacketPayload.Type<RestockRequestPayload> type() {
        return TYPE;
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(targets.size());
        for (RestockTarget target : targets) {
            buffer.writeUtf(target.itemId(), MAX_ITEM_ID_LENGTH);
            buffer.writeVarInt(target.targetCount());
        }
    }

    private static RestockRequestPayload decode(RegistryFriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 1 || count > RequestValidator.MAX_ENTRIES) {
            throw new DecoderException("Restock request must contain 1 to 16 entries; got " + count);
        }

        List<RestockTarget> targets = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            targets.add(new RestockTarget(buffer.readUtf(MAX_ITEM_ID_LENGTH), buffer.readVarInt()));
        }
        return new RestockRequestPayload(targets);
    }
}
