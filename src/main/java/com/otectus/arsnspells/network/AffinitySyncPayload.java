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

/**
 * Server -> client sync of one affinity school's level. {@code typeName} is the
 * full school id (e.g. {@code "irons_spellbooks:fire"}); the client mirrors
 * whatever key it receives, so it needs no school registry and no Iron's classes.
 */
public record AffinitySyncPayload(String typeName, int level) implements CustomPacketPayload {

    /** Wire cap for the school id (ANS-MED-016), aligned with Loom school id limits. */
    public static final int MAX_ID_LENGTH = AffinitySnapshotAssembler.MAX_ID_LENGTH;

    /** Affinity is defined on [0,100]; anything else is a malformed or hostile packet. */
    private static final int MAX_LEVEL = AffinitySnapshotAssembler.MAX_LEVEL;

    /** Clamp at construction so nothing downstream has to trust the wire (ANS-MED-016). */
    public AffinitySyncPayload {
        if (typeName == null || typeName.length() > MAX_ID_LENGTH) {
            typeName = "";
        }
        level = Math.max(0, Math.min(MAX_LEVEL, level));
    }

    public static final Type<AffinitySyncPayload> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(ArsNSpells.MODID, "affinity_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AffinitySyncPayload> STREAM_CODEC =
        StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_ID_LENGTH), AffinitySyncPayload::typeName,
            ByteBufCodecs.INT,                       AffinitySyncPayload::level,
            AffinitySyncPayload::new
        );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handleOnClient(AffinitySyncPayload p, IPayloadContext ctx) {
        ClientHandler.apply(p, ctx);
    }

    @OnlyIn(Dist.CLIENT)
    private static final class ClientHandler {
        static void apply(AffinitySyncPayload p, IPayloadContext ctx) {
            if (p.typeName().isEmpty()) {
                return;
            }
            net.minecraft.world.entity.player.Player player = ctx.player();
            if (player == null) return;
            AffinityData data = player.getData(AttachmentTypes.AFFINITY.get());
            data.setLevel(p.typeName(), p.level());
        }
    }
}
