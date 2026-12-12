package dev.buildprintae2.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import io.netty.buffer.Unpooled;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import io.netty.handler.codec.DecoderException;

import dev.buildprintae2.restock.RestockTarget;

import org.junit.jupiter.api.Test;

class RestockRequestPayloadTest {
    @Test
    void roundTripsBoundedTargets() {
        RestockRequestPayload original = new RestockRequestPayload(List.of(
                new RestockTarget("minecraft:stone", 64),
                new RestockTarget("minecraft:water_bucket", 1)));
        RegistryFriendlyByteBuf buffer = buffer();

        RestockRequestPayload.STREAM_CODEC.encode(buffer, original);
        RestockRequestPayload decoded = RestockRequestPayload.STREAM_CODEC.decode(buffer);

        assertThat(decoded).isEqualTo(original);
        assertThat(buffer.readableBytes()).isZero();
    }

    @Test
    void decoderRejectsExcessiveEntryCountBeforeAllocatingTheList() {
        RegistryFriendlyByteBuf buffer = buffer();
        buffer.writeVarInt(17);

        assertThatThrownBy(() -> RestockRequestPayload.STREAM_CODEC.decode(buffer))
                .isInstanceOf(DecoderException.class)
                .hasMessageContaining("16");
    }

    @Test
    void decoderRejectsEmptyRequests() {
        RegistryFriendlyByteBuf buffer = buffer();
        buffer.writeVarInt(0);

        assertThatThrownBy(() -> RestockRequestPayload.STREAM_CODEC.decode(buffer))
                .isInstanceOf(DecoderException.class);
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(
                Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
    }
}
