package com.otectus.arsnspells.client;

import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.network.AffinitySnapshotAssembler;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ANS-HIGH-019: marked {@code @OnlyIn(Dist.CLIENT)} so this class is not classloaded
 * on dedicated servers. The DistExecutor double-lambda at the call site
 * ({@link com.otectus.arsnspells.network.AffinitySyncPacket}) defers invocation but
 * not classload; the outer lambda's bytecode references this type, so without the
 * annotation a stray classload on the server would NoClassDefFoundError on Minecraft.
 */
@OnlyIn(Dist.CLIENT)
public final class ClientAffinityPacketHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(ClientAffinityPacketHandler.class);
    private static final AffinitySnapshotAssembler ASSEMBLER = new AffinitySnapshotAssembler();

    private ClientAffinityPacketHandler() {}

    public static void reset() {
        ASSEMBLER.reset();
    }

    public static void apply(String typeName, int level) {
        apply(java.util.Map.of(typeName, level), false, 0, 0, 1);
    }

    public static void apply(java.util.Map<String, Integer> levels, boolean replacement) {
        apply(levels, replacement, 0, 0, 1);
    }

    public static void apply(java.util.Map<String, Integer> levels, boolean replacement,
                             int snapshotId, int partIndex, int totalParts) {
        // ANS-LOW-001: Minecraft.getInstance() never returns null in any documented version;
        // the previous mc == null check was dead. Only the player can be null (between worlds).
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        if (replacement) {
            java.util.Optional<java.util.Map<String, Integer>> complete =
                ASSEMBLER.accept(snapshotId, partIndex, totalParts, levels);
            if (complete.isEmpty()) {
                return;
            }
            mc.player.getCapability(AffinityData.AFFINITY_DATA).ifPresent(data -> data.replaceLevels(complete.get()));
            return;
        }
        mc.player.getCapability(AffinityData.AFFINITY_DATA).ifPresent(data -> levels.forEach(data::setLevel));
    }
}
