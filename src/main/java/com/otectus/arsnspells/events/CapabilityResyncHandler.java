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

    /**
     * Last snapshot values sent per player so login + delayed tick-1 pass deduplicate unchanged
     * affinity, cooldown and resonance packets (ANS-24). Cleared on logout and server stop.
     */
    static final class SentState {
        Map<String, Integer> affinity;
        long[] cooldownEnds;
        Float resonance;
    }

    private static final java.util.Map<java.util.UUID, SentState> LAST_SENT =
        new java.util.concurrent.ConcurrentHashMap<>();

    private static final java.util.concurrent.atomic.AtomicLong AFFINITY_PACKETS_SENT =
        new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong COOLDOWN_PACKETS_SENT =
        new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong RESONANCE_PACKETS_SENT =
        new java.util.concurrent.atomic.AtomicLong();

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

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            LAST_SENT.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        LAST_SENT.clear();
    }

    /** Re-apply local progression and equipment modifiers only, with no packet emission (ANS-24). */
    public static void rebuildLocal(ServerPlayer player) {
        ProgressionHandler.reapplyAll(player);
        EquipmentIntegration.recomputeFor(player);
    }

    /** Full rebuild + forced snapshot emission (used on respawn, dimension change, and mode changes). */
    public static void resync(ServerPlayer player) {
        rebuildLocal(player);
        syncSnapshotsIfChanged(player, true);
    }

    /** Emit initial or changed snapshots only (ANS-24 login & deferred tick-1 deduplication). */
    public static void syncSnapshotsIfChanged(ServerPlayer player, boolean force) {
        syncAffinityIfChanged(player, force);
        syncCooldownsIfChanged(player, force);
        syncResonanceIfChanged(player, force);
    }

    public static void syncAffinity(ServerPlayer player) {
        syncAffinityIfChanged(player, true);
    }

    public static void syncAffinityIfChanged(ServerPlayer player, boolean force) {
        AffinityData data = player.getData(AttachmentTypes.AFFINITY.get());
        Map<String, Integer> tracked = new java.util.LinkedHashMap<>();
        data.getAllLevels().forEach((key, level) -> {
            if (AnsConfig.ENABLE_AFFINITY_SYSTEM.get() && level != null && level > 0) {
                tracked.put(key, level);
            }
        });
        SentState state = LAST_SENT.computeIfAbsent(player.getUUID(), ignored -> new SentState());
        if (!shouldSendAffinity(state, tracked, force)) {
            return;
        }
        for (AffinityBulkSyncPayload payload : AffinityBulkSyncPayload.snapshot(SNAPSHOT_ID.getAndIncrement(), tracked)) {
            PacketHandler.sendToClient(payload, player);
            AFFINITY_PACKETS_SENT.incrementAndGet();
        }
    }

    public static void syncCooldownsIfChanged(ServerPlayer player, boolean force) {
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
        SentState state = LAST_SENT.computeIfAbsent(player.getUUID(), ignored -> new SentState());
        if (!shouldSendCooldowns(state, ends, force)) {
            return;
        }
        PacketHandler.sendToClient(CooldownSyncPayload.snapshot(ends), player);
        COOLDOWN_PACKETS_SENT.incrementAndGet();
    }

    public static void syncResonanceIfChanged(ServerPlayer player, boolean force) {
        float value;
        if (!AnsConfig.ENABLE_RESONANCE_SYSTEM.get() || !IronsCompat.isLoaded()) {
            value = 1.0f;
        } else {
            ResonanceManager.computeResonance(player);
            value = (float) ResonanceManager.getResonance(player);
        }
        SentState state = LAST_SENT.computeIfAbsent(player.getUUID(), ignored -> new SentState());
        if (!shouldSendResonance(state, value, force)) {
            return;
        }
        PacketHandler.sendToClient(new ResonanceSyncPayload(value), player);
        RESONANCE_PACKETS_SENT.incrementAndGet();
    }

    static boolean shouldSendAffinity(SentState state, Map<String, Integer> next, boolean force) {
        if (!force && state.affinity != null && state.affinity.equals(next)) {
            return false;
        }
        state.affinity = new java.util.LinkedHashMap<>(next);
        return true;
    }

    static boolean shouldSendCooldowns(SentState state, long[] next, boolean force) {
        if (!force && state.cooldownEnds != null && java.util.Arrays.equals(state.cooldownEnds, next)) {
            return false;
        }
        state.cooldownEnds = next.clone();
        return true;
    }

    static boolean shouldSendResonance(SentState state, float next, boolean force) {
        if (!force && state.resonance != null && Float.compare(state.resonance, next) == 0) {
            return false;
        }
        state.resonance = next;
        return true;
    }

    public static long affinityPacketsSentForDiagnostics() { return AFFINITY_PACKETS_SENT.get(); }
    public static long cooldownPacketsSentForDiagnostics() { return COOLDOWN_PACKETS_SENT.get(); }
    public static long resonancePacketsSentForDiagnostics() { return RESONANCE_PACKETS_SENT.get(); }
}
