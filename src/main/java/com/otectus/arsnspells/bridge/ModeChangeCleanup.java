package com.otectus.arsnspells.bridge;

import com.otectus.arsnspells.contract.ResourceUnit;
import com.otectus.arsnspells.events.CapabilityResyncHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Puts every online player back into a consistent state when the mana mode or the feature
 * toggles change under them (audit V14). Same sequence as the Forge 1.20.1 build.
 *
 * <p>The sequence per player is fixed and is the whole point:
 *
 * <ol>
 *   <li><b>removeAll</b> - {@link AnsFeatureCleanup} strips every ANS-owned modifier under
 *       every current and legacy identity, with no gate at all.</li>
 *   <li><b>recompute</b> - the features that are <em>now</em> enabled re-apply their
 *       contributions from scratch (equipment, progression and the client snapshots through
 *       {@link CapabilityResyncHandler#resync}, then the ISS_PRIMARY potion redirect).</li>
 *   <li><b>clamp</b> - the migration rule below is applied to the current pool.</li>
 *   <li><b>synchronize</b> - the clamped value is sent through the owning mod's own sync.</li>
 * </ol>
 *
 * <p><b>The migration rule.</b> A mode change can lower a player's maximum. The pool is clamped
 * into {@code [0, newMax]} and the delta is logged; it is never raised to meet a higher new
 * maximum, because mana the player never had is not theirs, and never driven below zero.
 *
 * <p><b>Progression data is preserved.</b> Only the transient attribute modifier is removed;
 * the persisted per-school cast counts are untouched.
 *
 * <p>{@link BridgeManager#refreshMode()} runs {@link #reconcileAll()}, so config load, config
 * reload and {@code /ans mode set} all reconcile.
 */
public final class ModeChangeCleanup {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModeChangeCleanup.class);

    /** Below this, a clamp is float noise from the round trip and not worth a log line. */
    private static final float CLAMP_LOG_THRESHOLD = 0.01f;

    private ModeChangeCleanup() {}

    /** Reconcile every online player on the server thread. */
    public static void reconcileAll() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            try {
                reconcile(player);
            } catch (Exception e) {
                LOGGER.error("Failed to reconcile {} after a mode or config change",
                    player.getName().getString(), e);
            }
        }
    }

    /** removeAll, recompute, clamp, synchronize - for one player. */
    public static void reconcile(ServerPlayer player) {
        int removed = rebuildLocal(player);
        if (clampAndSynchronize(player, removed)) {
            NativeManaSync.send(player);
        }
        CapabilityResyncHandler.syncSnapshotsIfChanged(player, true);
    }

    /**
     * Delayed login pass at tick-1 end (ANS-24): rebuilds local modifiers after vanilla equipment
     * attributes settle, clamps and syncs native mana, and resends client snapshots ONLY if their
     * values actually changed since the initial login snapshot.
     */
    public static void reconcileLoginDeferred(ServerPlayer player) {
        int removed = rebuildLocal(player);
        if (clampAndSynchronize(player, removed)) {
            NativeManaSync.send(player);
        }
        CapabilityResyncHandler.syncSnapshotsIfChanged(player, false);
    }

    /**
     * removeAll and recompute, without the clamp: steps 1 and 2 only. A login runs this, and the
     * deferred {@link #reconcileLoginDeferred} at the player's first tick end, because vanilla
     * applies equipment attribute modifiers in that tick; a maximum read at login lacks every gear
     * contribution. Sends initial snapshots once (including cooldowns) without duplicating packets
     * already sent by dedicated login handlers (ANS-24).
     *
     * @return the number of stale ANS modifiers removed
     */
    public static int rebuild(ServerPlayer player) {
        int removed = rebuildLocal(player);
        CapabilityResyncHandler.syncSnapshotsIfChanged(player, false);
        return removed;
    }

    private static int rebuildLocal(ServerPlayer player) {
        int removed = AnsFeatureCleanup.removeAll(player);
        CapabilityResyncHandler.rebuildLocal(player);
        if (com.otectus.arsnspells.compat.IronsCompat.isLoaded()) {
            com.otectus.arsnspells.equipment.PotionContributions.reconcile(player);
        }
        return removed;
    }

    private static boolean clampAndSynchronize(ServerPlayer player, int removedModifiers) {
        ResourceUnit unit = BridgeManager.getRoutingSnapshot().authoritativeUnit();
        if (unit == null) {
            return false;
        }
        IManaBridge bridge = BridgeManager.getBridge();
        return clampChecked(bridge, player, unit, removedModifiers);
    }

    static boolean clampChecked(IManaBridge bridge, net.minecraft.world.entity.player.Player player,
                                ResourceUnit unit, int removedModifiers) {
        if (bridge == null || player == null || unit == null) {
            return false;
        }
        return clampChecked(
            () -> bridge.readCheckedPool(player),
            clamped -> bridge.setMana(player, (float) clamped),
            unit,
            player.getName().getString(),
            removedModifiers
        );
    }

    /** Bootstrap-free core of ANS-11 checked mode-change clamping. */
    public static boolean clampChecked(
            java.util.function.Supplier<java.util.Optional<IManaBridge.PoolReading>> reader,
            java.util.function.DoubleConsumer writer,
            ResourceUnit unit,
            String playerName,
            int removedModifiers) {
        if (reader == null || writer == null || unit == null) {
            return false;
        }
        java.util.Optional<IManaBridge.PoolReading> opt;
        try {
            opt = reader.get();
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
        if (opt == null || opt.isEmpty() || !opt.get().isValid()) {
            return false;
        }
        double current = opt.get().current();
        double max = opt.get().max();
        double clampedDouble = Math.max(0.0, Math.min(current, max));
        float clamped = (float) clampedDouble;
        if (!Float.isFinite(clamped)) {
            return false;
        }
        if (Math.abs(clampedDouble - current) >= CLAMP_LOG_THRESHOLD) {
            LOGGER.info("Mode/config change clamped {}'s {} pool from {} to {} (new max {}, "
                    + "delta {}); {} stale ANS modifier(s) were removed first",
                playerName, unit, current, clamped, max, clampedDouble - current,
                removedModifiers);
        }
        writer.accept(clamped);
        return true;
    }
}
