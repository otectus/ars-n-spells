package com.otectus.arsnspells.bridge;

import com.otectus.arsnspells.contract.ResourceUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Puts every online player back into a consistent state when the mana mode or the feature
 * toggles change under them (audit V14).
 *
 * <p>Closes the finding that a mode or config change bumped {@link BridgeManager}'s routing
 * generation and nothing else. The per-player transient state - the Iron's max-mana ceiling,
 * the mirrored gear and potion bonuses, the progression spell-power modifier - was only ever
 * rebuilt by an equipment change, a login or a respawn, and every one of those rebuild paths
 * was itself gated on the feature being enabled. Disable a feature and its bonus stayed on the
 * player until they next died; enable one and the ceiling stayed missing until they next
 * swapped a helmet.
 *
 * <p>The sequence per player is fixed and is the whole point:
 *
 * <ol>
 *   <li><b>removeAll</b> - {@link AnsFeatureCleanup} strips every ANS-owned modifier under
 *       every current and legacy identity, with no gate at all.</li>
 *   <li><b>recompute</b> - the features that are <em>now</em> enabled re-apply their
 *       contributions from scratch.</li>
 *   <li><b>clamp</b> - the migration rule below is applied to the current pool.</li>
 *   <li><b>synchronize</b> - the clamped value is written back through the owning mod's own
 *       setter, which is that mod's client-sync path.</li>
 * </ol>
 *
 * <p><b>The migration rule.</b> A mode change can lower a player's maximum. The pool is clamped
 * into {@code [0, newMax]} and the delta is logged; it is never raised to meet a higher new
 * maximum, because mana the player never had is not theirs, and never driven below zero. This
 * touches transient state only - no capability data is rewritten and
 * {@code AnsDataVersion} does not move.
 *
 * <p><b>Progression data is preserved.</b> Only the transient attribute modifier is removed;
 * the persisted per-school cast counts are untouched, so re-enabling the feature restores the
 * same bonus rather than starting the player at zero.
 *
 */
public final class ModeChangeCleanup {

    private static final Logger LOGGER = LoggerFactory.getLogger(ModeChangeCleanup.class);

    /** Below this, a clamp delta is float noise rather than a mana loss worth reporting. */
    private static final float CLAMP_LOG_THRESHOLD = 0.01f;

    private ModeChangeCleanup() {
    }

    /**
     * Reconcile every online player. Safe to call when no server is running (config reloads
     * can fire on the client before a world exists) and safe to call repeatedly.
     */
    public static void reconcileAll() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return;
        // ANS-12: clear policy-dependent equipment caches before any player is read.
        com.otectus.arsnspells.equipment.EquipmentIntegration.clearAllCaches();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            try {
                reconcile(player);
            } catch (Exception e) {
                LOGGER.error("Failed to reconcile {} after a mode or config change",
                    player.getName().getString(), e);
            }
        }
    }

    /** The four steps, in order, for one player. */
    public static void reconcile(ServerPlayer player) {
        // 1. removeAll - ungated, so a feature that has just been turned off still has its
        //    modifier taken away by something that is still running.
        int removed = AnsFeatureCleanup.removeAll(player);

        // ANS-12: drop this player's cached equipment data before reading contributions so a
        // live policy toggle cannot reuse stale enchantment/curio totals within the 1s TTL.
        com.otectus.arsnspells.equipment.EquipmentIntegration.clearCache(player);

        // 2. Recompute whatever is enabled now. Both helpers below re-read the live config and
        //    the fresh routing snapshot, and both are no-ops for a feature that is off.
        com.otectus.arsnspells.events.EquipmentHandler.recomputeContributions(player);
        com.otectus.arsnspells.events.ProgressionHandler.reapplyAllBonuses(player);
        if (BridgeManager.getNativeIronsBridge() != null) {
            com.otectus.arsnspells.equipment.PotionContributions.reconcile(player);
        }

        // 3 + 4. Clamp under the migration rule, then write it back through the owning mod.
        if (clampAndSynchronize(player, removed)) {
            NativeManaSync.send(player);
        }
        com.otectus.arsnspells.events.CapabilityResyncHandler.syncAll(player);
    }

    /**
     * Clamp the authoritative pool into {@code [0, max]} and write it back.
     *
     * <p>ANS-11: reads both current balance and ceiling via {@link IManaBridge#readCheckedPool}
     * on the same authoritative route. On unreadable/missing capability, non-finite values,
     * invalid maximum or unknown routing, skips the write cleanly instead of writing a fallback
     * zero or default cap into a real pool.
     */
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
