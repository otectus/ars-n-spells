package com.otectus.arsnspells.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies unknown Glyph Press actions are preserved for explicit server rejection rather than coerced. */
class GlyphPressActionPayloadTest {

    private static LoomRequestContext context() {
        return new LoomRequestContext(5, UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64), "b".repeat(64));
    }

    @Test
    void unknownActionIsNotCoercedToInscribeOnConstructionOrWire() {
        GlyphPressActionPayload sent = new GlyphPressActionPayload(99, context());
        assertEquals(99, sent.action(), "unknown actions must stay unknown so server handler rejects them");

        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        GlyphPressActionPayload.STREAM_CODEC.encode(buffer, sent);
        GlyphPressActionPayload received = GlyphPressActionPayload.STREAM_CODEC.decode(buffer);
        assertEquals(99, received.action());
        assertEquals(sent.context(), received.context());
    }
}
