package com.otectus.arsnspells.network;

import com.otectus.arsnspells.cooldown.CooldownCategory;
import com.otectus.arsnspells.cooldown.UnifiedCooldownManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public class CooldownSyncPacket {
    private final String categoryName;
    private final long timestamp;
    private final long[] snapshot;

    public CooldownSyncPacket(CooldownCategory category, long timestamp) {
        this.categoryName = category.name();
        this.timestamp = timestamp;
        this.snapshot = null;
    }

    private CooldownSyncPacket(long[] ends) {
        if (ends.length != CooldownCategory.values().length) throw new IllegalArgumentException("Incomplete cooldown snapshot");
        this.categoryName = "*";
        this.timestamp = 0;
        this.snapshot = ends.clone();
    }

    public static CooldownSyncPacket snapshot(long[] ends) {
        return new CooldownSyncPacket(ends);
    }

    public CooldownSyncPacket(FriendlyByteBuf buf) {
        // ANS-MED-016: bounded readUtf.
        this.categoryName = buf.readUtf(32);
        if ("*".equals(categoryName)) {
            snapshot = new long[CooldownCategory.values().length];
            for (int i = 0; i < snapshot.length; i++) snapshot[i] = bounded(buf.readLong());
            timestamp = 0;
        } else {
            snapshot = null;
            timestamp = bounded(buf.readLong());
        }
    }

    private static long bounded(long timestamp) {
        return Math.max(0L, Math.min(timestamp, 1_000_000_000_000L));
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeUtf(categoryName, 32);
        if (snapshot == null) buf.writeLong(timestamp);
        else for (long end : snapshot) buf.writeLong(end);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (context == null) {
            return;
        }
        context.enqueueWork(() -> {
            // Client-mirror write wrapped in a Dist guard, matching
            // AffinitySyncPacket/ResonanceSyncPacket. PLAY_TO_CLIENT registration
            // already blocks server-side delivery; this keeps the sibling packets
            // structurally identical so none of them can regress alone.
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                if (snapshot != null) {
                    UnifiedCooldownManager.getClientTracker().replace(snapshot);
                    return;
                }
                try {
                    CooldownCategory cat = CooldownCategory.valueOf(categoryName);
                    UnifiedCooldownManager.setClientCooldownEnd(cat, timestamp);
                } catch (IllegalArgumentException ignored) {
                }
            });
        });
        context.setPacketHandled(true);
    }
}
