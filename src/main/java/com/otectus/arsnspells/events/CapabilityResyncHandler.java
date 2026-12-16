package com.otectus.arsnspells.events;

import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.augmentation.ResonanceManager;
import com.otectus.arsnspells.compat.IronsCompat;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.cooldown.CooldownCategory;
import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.data.AttachmentTypes;
import com.otectus.arsnspells.data.CooldownData;
import com.otectus.arsnspells.equipment.EquipmentIntegration;
import com.otectus.arsnspells.network.AffinityBulkSyncPayload;
import com.otectus.arsnspells.network.CooldownSyncPayload;
import com.otectus.arsnspells.network.PacketHandler;
import com.otectus.arsnspells.network.ResonanceSyncPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Map;

/**
 * Single owner of per-player capability/attribute resync across the two
 * player-state transitions that drop transient state: <b>respawn</b> and
 * <b>dimension change</b>.
 *
 * <p>The NeoForge attachment data itself survives death via {@code copyOnDeath}
 * ({@link AttachmentTypes}); what is lost is (i) the <em>transient</em> Iron's
 * attribute modifiers that progression and equipment apply with
 * {@code addTransientModifier} and (ii) the client-side mirror of affinity /
 * cooldown / resonance. This handler replays both.
 *
 * <p>Login is intentionally NOT handled here — it is already covered by
 * {@link AffinitySyncOnLoginHandler}, {@link ProgressionHandler#onPlayerLogin},
 * {@link EquipmentHandler#onPlayerLogin}, and {@link ResonanceEvents} — so
 * adding it here would double-send. This restores the respawn/dimension parity
 * the Forge 1.20.1 {@code CapabilityResyncHandler} (2.0.0) provided.
 *
 * <p>Registered unconditionally: it holds no direct Iron's imports (resonance
 * and equipment are reached through port classes that gate Iron's access
 * internally), so it is dedicated-server safe without Iron's.
 */
@EventBusSubscriber(modid = ArsNSpells.MODID)
public final class CapabilityResyncHandler {

    private static final java.util.concurrent.atomic.AtomicInteger SNAPSHOT_ID =
        new java.util.concurrent.atomic.AtomicInteger(1);

    private CapabilityResyncHandler() {}

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            resync(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            resync(player);
        }
    }

    public static void resync(ServerPlayer player) {
        syncAffinity(player);
        syncCooldowns(player);
        syncResonance(player);
        ProgressionHandler.reapplyAll(player);
        EquipmentIntegration.recomputeFor(player);
    }

    public static void syncAffinity(ServerPlayer player) {
        AffinityData data = player.getData(AttachmentTypes.AFFINITY.get());
        Map<String, Integer> tracked = new java.util.LinkedHashMap<>();
        data.getAllLevels().forEach((key, level) -> {
            if (AnsConfig.ENABLE_AFFINITY_SYSTEM.get() && level != null && level > 0) {
                tracked.put(key, level);
            }
        });
        for (AffinityBulkSyncPayload payload : AffinityBulkSyncPayload.snapshot(SNAPSHOT_ID.getAndIncrement(), tracked)) {
            PacketHandler.sendToClient(payload, player);
        }
    }

    private static void syncCooldowns(ServerPlayer player) {
        CooldownData data = player.getData(AttachmentTypes.COOLDOWN.get());
        long now = player.level().getGameTime();
        var categories = CooldownCategory.values();
        long[] ends = new long[categories.length];
        if (data != null && com.otectus.arsnspells.cooldown.UnifiedCooldownManager.isEnabled()) {
            for (CooldownCategory category : categories) {
                long end = data.getLastCast(category);
                if (end > now) ends[category.ordinal()] = end;
            }
        }
        PacketHandler.sendToClient(CooldownSyncPayload.snapshot(ends), player);
    }

    private static void syncResonance(ServerPlayer player) {
        if (!AnsConfig.ENABLE_RESONANCE_SYSTEM.get() || !IronsCompat.isLoaded()) {
            PacketHandler.sendToClient(new ResonanceSyncPayload(1.0f), player);
            return;
        }
        ResonanceManager.computeResonance(player);
        PacketHandler.sendToClient(
            new ResonanceSyncPayload((float) ResonanceManager.getResonance(player)), player);
    }
}
