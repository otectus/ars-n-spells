package com.otectus.arsnspells.network;

import com.otectus.arsnspells.glyph.behavior.GlyphBehavior;
import com.otectus.arsnspells.glyph.behavior.GlyphLiveSnapshot;
import com.otectus.arsnspells.glyph.recipe.GlyphMappingSnapshot;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Encodes one paired mapping/live publication and reuses it for every player in that generation. */
public final class GlyphPublication {
    private static final Logger LOGGER = LoggerFactory.getLogger(GlyphPublication.class);
    private static final AtomicLong PUBLICATIONS = new AtomicLong();
    private static Publication cached;

    private record Publication(GlyphMappingSnapshot mappings, GlyphLiveSnapshot facts,
                               GlyphMappingSyncPacket mappingPacket, GlyphLiveSyncPacket livePacket) {}

    private GlyphPublication() {}

    public static boolean canEncodeMappings(GlyphMappingSnapshot mappings) {
        return mappingBytes(Long.MAX_VALUE, mappings) != null;
    }

    public static boolean canEncodeLive(GlyphLiveSnapshot live) {
        return liveBytes(Long.MAX_VALUE, live) != null;
    }

    public static void send(ServerPlayer player) {
        send(List.of(player));
    }

    public static void send(Collection<ServerPlayer> players) {
        if (players.isEmpty()) return;
        GlyphMappingSnapshot mappings = GlyphMappingSnapshot.current();
        GlyphLiveSnapshot facts = GlyphBehavior.live();
        Publication publication = cached;
        if (publication == null || publication.mappings() != mappings || publication.facts() != facts) {
            long id = PUBLICATIONS.incrementAndGet();
            byte[] mapping = mappingBytes(id, mappings);
            byte[] live = liveBytes(id, facts);
            if (mapping == null || live == null) {
                LOGGER.error("[Glyph] In-force behaviour could not be encoded; disconnecting players with an explicit sync failure");
                for (ServerPlayer player : players) player.connection.disconnect(
                    net.minecraft.network.chat.Component.translatable("ars_n_spells.glyph.sync_unavailable"));
                return;
            }
            publication = new Publication(mappings, facts, GlyphMappingSyncPacket.encoded(id, mapping), GlyphLiveSyncPacket.encoded(id, live));
            cached = publication;
        }
        for (ServerPlayer player : players) {
            PacketHandler.sendToClient(publication.mappingPacket(), player);
            PacketHandler.sendToClient(publication.livePacket(), player);
        }
    }

    public static void reset() {
        cached = null;
    }

    private static byte[] mappingBytes(long id, GlyphMappingSnapshot mappings) {
        return encode(GlyphMappingSyncPacket.MAX_PAYLOAD_BYTES, new GlyphMappingSyncPacket(id, mappings.clientView())::toBytes,
            bytes -> new GlyphMappingSyncPacket(bytes).view() != null);
    }

    private static byte[] liveBytes(long id, GlyphLiveSnapshot live) {
        return encode(GlyphLiveSyncPacket.MAX_PAYLOAD_BYTES, new GlyphLiveSyncPacket(id, live)::toBytes,
            bytes -> new GlyphLiveSyncPacket(bytes).snapshot() != null);
    }

    private static byte[] encode(int limit, Consumer<FriendlyByteBuf> writer, java.util.function.Predicate<FriendlyByteBuf> reader) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(256, limit));
        try {
            writer.accept(buffer);
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.getBytes(0, bytes);
            return reader.test(buffer) ? bytes : null;
        } catch (RuntimeException unwritable) {
            LOGGER.debug("[Glyph] Unrepresentable imported-glyph behaviour: {}", unwritable.toString());
            return null;
        } finally {
            buffer.release();
        }
    }
}
