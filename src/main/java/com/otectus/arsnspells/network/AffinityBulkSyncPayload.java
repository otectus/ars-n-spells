package com.otectus.arsnspells.network;

import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.data.AttachmentTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server to client sync of a player's <em>entire</em> affinity map in one packet.
 *
 * <p>Replaces the one-packet-per-school burst the full resyncs used to send. That pattern was
 * inherited from the 1.20.1 line, where affinity was a fixed 16-value enum and the burst was
 * bounded at 16. This port deliberately re-keyed affinity to full school ids so every Iron's
 * addon school is tracked - a real improvement, but it turned a bounded burst into an
 * unbounded one, and the resync runs on login, on respawn <em>and</em> on every dimension
 * change. A modpack with several school-adding addons pays that per player per nether portal.
 *
 * <p>{@link AffinitySyncPayload} stays for single-school deltas, which is what the cast and
 * decay handlers actually produce.
 */
public record AffinityBulkSyncPayload(int snapshotId, int partIndex, int totalParts, Map<String, Integer> levels)
        implements CustomPacketPayload {

    /** Wire cap for the school id, aligned with Loom and Forge affinity sync limits. */
    public static final int MAX_ID_LENGTH = AffinitySnapshotAssembler.MAX_ID_LENGTH;

    /** Affinity is defined on [0,100]; anything else is malformed or hostile. */
    private static final int MAX_LEVEL = AffinitySnapshotAssembler.MAX_LEVEL;

    /** Maximum entries carried per snapshot chunk. */
    private static final int MAX_SCHOOLS = AffinitySnapshotAssembler.CHUNK_SIZE;

    public AffinityBulkSyncPayload(Map<String, Integer> levels) {
        this(0, 0, 1, levels);
    }

    /** Sanitize at construction so nothing downstream has to trust the wire (ANS-MED-016). */
    public AffinityBulkSyncPayload {
        totalParts = Math.max(1, Math.min(AffinitySnapshotAssembler.MAX_PARTS, totalParts));
        partIndex = Math.max(0, Math.min(totalParts - 1, partIndex));
        Map<String, Integer> clean = new LinkedHashMap<>();
        if (levels != null) {
            levels.forEach((key, level) -> {
                if (key == null || key.isEmpty() || key.length() > MAX_ID_LENGTH
                        || level == null || clean.size() >= MAX_SCHOOLS) {
                    return;
                }
                clean.put(key, Math.max(0, Math.min(MAX_LEVEL, level)));
            });
        }
        levels = Map.copyOf(clean);
    }

    public static java.util.List<AffinityBulkSyncPayload> snapshot(int snapshotId, Map<String, Integer> levels) {
        java.util.List<AffinitySnapshotAssembler.Part> parts = AffinitySnapshotAssembler.split(snapshotId, levels);
        java.util.List<AffinityBulkSyncPayload> out = new java.util.ArrayList<>(parts.size());
        for (AffinitySnapshotAssembler.Part part : parts) {
            out.add(new AffinityBulkSyncPayload(part.snapshotId(), part.partIndex(), part.totalParts(), part.entries()));
        }
        return java.util.List.copyOf(out);
    }

    public static final Type<AffinityBulkSyncPayload> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(ArsNSpells.MODID, "affinity_bulk_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AffinityBulkSyncPayload> STREAM_CODEC =
        StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AffinityBulkSyncPayload::snapshotId,
            ByteBufCodecs.VAR_INT, AffinityBulkSyncPayload::partIndex,
            ByteBufCodecs.VAR_INT, AffinityBulkSyncPayload::totalParts,
            ByteBufCodecs.map(
                size -> new LinkedHashMap<>(Math.min(size, MAX_SCHOOLS)),
                ByteBufCodecs.stringUtf8(MAX_ID_LENGTH),
                ByteBufCodecs.VAR_INT,
                MAX_SCHOOLS),
            AffinityBulkSyncPayload::levels,
            AffinityBulkSyncPayload::new
        );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handleOnClient(AffinityBulkSyncPayload p, IPayloadContext ctx) {
        ClientHandler.apply(p, ctx);
    }

    @OnlyIn(Dist.CLIENT)
    public static void resetClientAssembler() {
        ClientHandler.reset();
    }

    @OnlyIn(Dist.CLIENT)
    private static final class ClientHandler {
        private static final AffinitySnapshotAssembler ASSEMBLER = new AffinitySnapshotAssembler();

        static void reset() {
            ASSEMBLER.reset();
        }

        static void apply(AffinityBulkSyncPayload p, IPayloadContext ctx) {
            net.minecraft.world.entity.player.Player player = ctx.player();
            if (player == null) {
                return;
            }
            ASSEMBLER.accept(p.snapshotId(), p.partIndex(), p.totalParts(), p.levels()).ifPresent(complete -> {
                AffinityData data = player.getData(AttachmentTypes.AFFINITY.get());
                data.replaceLevels(complete);
            });
        }
    }
}
