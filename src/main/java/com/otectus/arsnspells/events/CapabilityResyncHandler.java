package com.otectus.arsnspells.events;

import com.otectus.arsnspells.affinity.AffinityType;
import com.otectus.arsnspells.augmentation.ResonanceManager;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.cooldown.CooldownCategory;
import com.otectus.arsnspells.data.AffinityData;
import com.otectus.arsnspells.data.CooldownData;
import com.otectus.arsnspells.network.AffinitySyncPacket;
import com.otectus.arsnspells.network.CooldownSyncPacket;
import com.otectus.arsnspells.network.PacketHandler;
import com.otectus.arsnspells.network.ResonanceSyncPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Single owner of bridge-capability resync across player-state transitions.
 *
 * <p>Before 2.0.0, only {@link com.otectus.arsnspells.events.AffinitySyncOnLoginHandler}
 * sent affinity on login; cooldown and resonance had partial coverage and no
 * respawn/dimension paths. Players saw stale HUDs after death or a Nether
 * transition until the next cast forced a per-event sync.
 *
 * <p>This handler subscribes to the three transition events and pushes a full
 * snapshot of every bridge-owned client-visible capability. Aura is no longer
 * tracked here — Covenant of the Seven owns the aura state and renders its
 * own HUD as of the aura-subsystem deletion.
 *
 * <p>The existing {@code ResonanceEvents.onPlayerLogin} also computes and
 * sends resonance on login; this handler skips resonance on login for the
 * same de-duplication reason, but adds the respawn/dimension paths it lacked.
 */
@Mod.EventBusSubscriber(modid = "ars_n_spells")
public final class CapabilityResyncHandler {

    private static final java.util.concurrent.atomic.AtomicInteger SNAPSHOT_ID =
        new java.util.concurrent.atomic.AtomicInteger(1);

    private CapabilityResyncHandler() {
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        syncAffinity(player);
        syncCooldowns(player);
        // Resonance login is handled by ResonanceEvents.onPlayerLogin (which
        // also recomputes the value).
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        syncAffinity(player);
        syncCooldowns(player);
        syncResonance(player);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        syncAffinity(player);
        syncCooldowns(player);
        syncResonance(player);
    }

    private static void syncAffinity(ServerPlayer player) {
        java.util.Map<String, Integer> levels = AnsConfig.ENABLE_AFFINITY_SYSTEM.get()
            ? player.getCapability(AffinityData.AFFINITY_DATA).map(AffinityData::getAllLevels).orElse(java.util.Map.of())
            : java.util.Map.of();
        for (AffinitySyncPacket packet : AffinitySyncPacket.snapshotPackets(SNAPSHOT_ID.getAndIncrement(), levels)) {
            PacketHandler.sendToClient(packet, player);
        }
    }

    private static void syncCooldowns(ServerPlayer player) {
        CooldownData data = player.getCapability(CooldownData.COOLDOWN_CAP).orElse(null);
        long now = player.level().getGameTime();
        var categories = CooldownCategory.values();
        long[] ends = new long[categories.length];
        if (data != null && com.otectus.arsnspells.cooldown.UnifiedCooldownManager.isEnabled()) {
            for (CooldownCategory category : categories) {
                long end = data.getLastCast(category);
                if (end > now) ends[category.ordinal()] = end;
            }
        }
        PacketHandler.sendToClient(CooldownSyncPacket.snapshot(ends), player);
    }

    private static void syncResonance(ServerPlayer player) {
        if (!AnsConfig.ENABLE_RESONANCE_SYSTEM.get() || !ModList.get().isLoaded("irons_spellbooks")) {
            PacketHandler.sendToClient(new ResonanceSyncPacket(1.0f), player);
            return;
        }
        ResonanceManager.computeResonance(player);
        PacketHandler.sendToClient(
            new ResonanceSyncPacket((float) ResonanceManager.getResonance(player)), player);
    }

    /** Called after every server config transition as well as ordinary player lifecycle events. */
    public static void syncAll(ServerPlayer player) {
        syncAffinity(player);
        syncCooldowns(player);
        syncResonance(player);
    }
}
