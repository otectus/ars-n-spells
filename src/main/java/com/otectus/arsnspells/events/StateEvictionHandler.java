package com.otectus.arsnspells.events;

import com.otectus.arsnspells.ArsNSpells;
import com.otectus.arsnspells.augmentation.ResonanceManager;
import com.otectus.arsnspells.combat.CombatDebugState;
import com.otectus.arsnspells.compat.ScrollLPTracker;
import com.otectus.arsnspells.spell.CrossCastContext;
import com.otectus.arsnspells.util.LogThrottle;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * One place that evicts every piece of per-player state this mod keeps outside the world save.
 *
 * <p>Four static stores hold entries keyed by player UUID (the last of them a pair of maps):
 * {@link ScrollLPTracker} (staged scroll costs), {@link ResonanceManager} (the damage
 * multiplier cache), {@link CrossCastContext} (in-flight cross-cast attempts) and
 * {@link CombatDebugState} (the last spell-damage snapshot each combat bridge took, read back
 * by {@code /ans debug combat}). The first three have an
 * opportunistic TTL that expires the <em>value</em> on the next touch by that same player, but
 * nothing removed the <em>key</em> — so on a long-lived server every player who ever logged in
 * stayed in all of them until restart, and a player who logged out mid-cast left a live
 * entry behind. The debug snapshots have no TTL at all: they are overwritten per hit and
 * outlive the session entirely unless they are evicted here.
 * {@code ResonanceManager.cleanupOfflinePlayers} and {@code ScrollLPTracker.clear} both
 * existed and both had zero callers.
 *
 * <p>Registered unconditionally: these maps are written on paths that do not require Iron's
 * Spellbooks, and eviction of an empty map costs nothing.
 *
 * <p>The periodic sweep restores {@code ANS-MED-028}: it fires once per 1200 server ticks
 * regardless of player count, rather than once per player per tick. It exists in addition to
 * the logout hook because a player can leave without a clean logout event (crash, timeout on
 * a proxy) and because dimension changes recreate the {@code ServerPlayer}.
 */
@Mod.EventBusSubscriber(modid = ArsNSpells.MODID)
public final class StateEvictionHandler {

    /** 1200 ticks = 60s at 20 TPS. */
    private static final int SWEEP_INTERVAL_TICKS = 1200;

    private static int sweepCounter = 0;

    private StateEvictionHandler() {}

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player == null) {
            return;
        }
        ScrollLPTracker.clear(player.getUUID());
        ResonanceManager.clear(player);
        CrossCastContext.clear(player);
        CombatDebugState.clear(player.getUUID());
        com.otectus.arsnspells.casting.AlternativePayment.forgetPlayer(player.getUUID());
        // Audit ANS-003: the server-side ring cache entry; the integrated client clears its own.
        com.otectus.arsnspells.compat.SanctifiedLegacyCompat.clearServerEntry(player.getUUID());
    }

    /**
     * Audit ANS-003: a clone (death, End return), a respawn or a dimension change hands the player a
     * new body or new surroundings; its ring state is read afresh rather than served from the cache.
     */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getEntity() != null && !event.getEntity().level().isClientSide())
            com.otectus.arsnspells.compat.SanctifiedLegacyCompat.clearServerEntry(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() != null && !event.getEntity().level().isClientSide())
            com.otectus.arsnspells.compat.SanctifiedLegacyCompat.clearServerEntry(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() != null && !event.getEntity().level().isClientSide())
            com.otectus.arsnspells.compat.SanctifiedLegacyCompat.clearServerEntry(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (++sweepCounter < SWEEP_INTERVAL_TICKS) {
            return;
        }
        sweepCounter = 0;
        MinecraftServer server = event.getServer();
        if (server != null) {
            ResonanceManager.cleanupOfflinePlayers(server);
            // Audit ANS-003: the ring cache returns to the online-player bound.
            java.util.List<java.util.UUID> online = new java.util.ArrayList<>();
            for (var player : server.getPlayerList().getPlayers()) online.add(player.getUUID());
            com.otectus.arsnspells.compat.SanctifiedLegacyCompat.retainServerEntries(online);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // Integrated server: the JVM survives world exit, so these statics carry into the next
        // world unless they are drained here.
        sweepCounter = 0;
        ScrollLPTracker.clearAll();
        com.otectus.arsnspells.spell.CastValidationScope.clearAll();
        ResonanceManager.clearAll();
        CrossCastContext.clearAll();
        CombatDebugState.clearAll();
        LogThrottle.clearAll();
        com.otectus.arsnspells.casting.DenialFeedbackThrottle.clearAll();
        com.otectus.arsnspells.bridge.ManaTrace.clearAll();
        com.otectus.arsnspells.compat.SanctifiedLegacyCompat.clearServerCache();
    }
}
