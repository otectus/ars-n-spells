package com.otectus.arsnspells.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

import com.otectus.arsnspells.affinity.AffinityType;

public class AffinitySyncPacket {
    public static final int MAX_ENTRIES = AffinitySnapshotAssembler.CHUNK_SIZE;
    public static final int MAX_PARTS = AffinitySnapshotAssembler.MAX_PARTS;
    public static final int MAX_ID_LENGTH = AffinitySnapshotAssembler.MAX_ID_LENGTH;

    private final java.util.Map<String, Integer> levels;
    private final boolean replacement;
    private final int snapshotId;
    private final int partIndex;
    private final int totalParts;

    public AffinitySyncPacket(AffinityType type, int level) {
        this(type.name(), level);
    }

    public AffinitySyncPacket(String school, int level) {
        this(java.util.Map.of(com.otectus.arsnspells.util.SchoolKeys.normalize(school), level), false);
    }

    public AffinitySyncPacket(java.util.Map<String, Integer> levels, boolean replacement) {
        this(levels, replacement, 0, 0, 1);
    }

    public AffinitySyncPacket(int snapshotId, int partIndex, int totalParts, java.util.Map<String, Integer> levels) {
        this(levels, true, snapshotId, partIndex, totalParts);
    }

    private AffinitySyncPacket(java.util.Map<String, Integer> levels, boolean replacement,
                               int snapshotId, int partIndex, int totalParts) {
        if (levels.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("Affinity snapshot chunk exceeds " + MAX_ENTRIES + " schools");
        }
        if (totalParts < 1 || totalParts > MAX_PARTS || partIndex < 0 || partIndex >= totalParts) {
            throw new IllegalArgumentException("Invalid affinity snapshot framing");
        }
        java.util.Map<String, Integer> clean = new java.util.TreeMap<>();
        levels.forEach((school, level) -> {
            String normalized = com.otectus.arsnspells.util.SchoolKeys.normalize(school);
            if (normalized.isEmpty() || normalized.length() > MAX_ID_LENGTH || level == null) {
                throw new IllegalArgumentException("Invalid affinity school key or level");
            }
            clean.put(normalized, Math.max(0, Math.min(AffinitySnapshotAssembler.MAX_LEVEL, level)));
        });
        this.levels = java.util.Map.copyOf(clean);
        this.replacement = replacement;
        this.snapshotId = snapshotId;
        this.partIndex = partIndex;
        this.totalParts = totalParts;
    }

    public static java.util.List<AffinitySyncPacket> snapshotPackets(int snapshotId, java.util.Map<String, Integer> levels) {
        java.util.Map<String, Integer> normalized = new java.util.TreeMap<>();
        if (levels != null) {
            levels.forEach((school, level) -> {
                String key = com.otectus.arsnspells.util.SchoolKeys.normalize(school);
                if (!key.isEmpty() && key.length() <= MAX_ID_LENGTH && level != null && level > 0) {
                    normalized.put(key, level);
                }
            });
        }
        java.util.List<AffinitySnapshotAssembler.Part> parts = AffinitySnapshotAssembler.split(snapshotId, normalized);
        java.util.List<AffinitySyncPacket> packets = new java.util.ArrayList<>(parts.size());
        for (AffinitySnapshotAssembler.Part part : parts) {
            packets.add(new AffinitySyncPacket(part.snapshotId(), part.partIndex(), part.totalParts(), part.entries()));
        }
        return java.util.List.copyOf(packets);
    }

    public java.util.Map<String, Integer> levels() { return levels; }
    public boolean replacement() { return replacement; }
    public int snapshotId() { return snapshotId; }
    public int partIndex() { return partIndex; }
    public int totalParts() { return totalParts; }

    public AffinitySyncPacket(FriendlyByteBuf buf) {
        replacement = buf.readBoolean();
        if (replacement) {
            snapshotId = buf.readVarInt();
            partIndex = buf.readVarInt();
            totalParts = buf.readVarInt();
            if (totalParts < 1 || totalParts > MAX_PARTS || partIndex < 0 || partIndex >= totalParts) {
                throw new IllegalArgumentException("Invalid affinity snapshot framing");
            }
        } else {
            snapshotId = 0;
            partIndex = 0;
            totalParts = 1;
        }
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) throw new IllegalArgumentException("Invalid affinity snapshot size");
        java.util.Map<String, Integer> clean = new java.util.TreeMap<>();
        for (int i = 0; i < count; i++) {
            clean.put(buf.readUtf(MAX_ID_LENGTH), Math.max(0, Math.min(AffinitySnapshotAssembler.MAX_LEVEL, buf.readInt())));
        }
        levels = java.util.Map.copyOf(clean);
    }

    public void toBytes(FriendlyByteBuf buf) {
        buf.writeBoolean(replacement);
        if (replacement) {
            buf.writeVarInt(snapshotId);
            buf.writeVarInt(partIndex);
            buf.writeVarInt(totalParts);
        }
        buf.writeVarInt(levels.size());
        levels.forEach((school, level) -> { buf.writeUtf(school, MAX_ID_LENGTH); buf.writeInt(level); });
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        if (context == null) {
            return;
        }
        context.enqueueWork(() ->
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                com.otectus.arsnspells.client.ClientAffinityPacketHandler.apply(
                    levels, replacement, snapshotId, partIndex, totalParts)));
        context.setPacketHandled(true);
    }
}
