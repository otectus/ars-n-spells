package com.otectus.arsnspells.events;

import com.otectus.arsnspells.bridge.IManaBridge;
import com.otectus.arsnspells.bridge.ModeChangeCleanup;
import com.otectus.arsnspells.contract.ResourceUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for ANS-11 (checked same-route pool reads + over-cap regen preservation)
 * and ANS-25 (bounded staggered unloaded-chunk retry cache).
 */
class RegenSynergyAndCheckedPoolTest {

    @Test
    void ans11_failingReadNeverWritesFallbackZeroOrDefault() {
        AtomicInteger writes = new AtomicInteger();

        // Failing read (throws) followed by writable backend -> 0 writes
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> { throw new IllegalStateException("capability unavailable"); },
            v -> writes.incrementAndGet(),
            ResourceUnit.IRONS_MANA, 5.0));
        assertFalse(ModeChangeCleanup.clampChecked(
            () -> { throw new IllegalStateException("capability unavailable"); },
            v -> writes.incrementAndGet(),
            ResourceUnit.IRONS_MANA, "tester", 1));

        // Missing capability (Optional.empty) -> 0 writes
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            Optional::empty, v -> writes.incrementAndGet(), ResourceUnit.ARS_MANA, 5.0));
        assertFalse(ModeChangeCleanup.clampChecked(
            Optional::empty, v -> writes.incrementAndGet(), ResourceUnit.ARS_MANA, "tester", 1));

        // NaN / non-finite / non-positive ceiling -> 0 writes
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(Double.NaN, 100.0)),
            v -> writes.incrementAndGet(), ResourceUnit.IRONS_MANA, 5.0));
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, 0.0)),
            v -> writes.incrementAndGet(), ResourceUnit.IRONS_MANA, 5.0));
        assertFalse(ModeChangeCleanup.clampChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, Double.POSITIVE_INFINITY)),
            v -> writes.incrementAndGet(), ResourceUnit.IRONS_MANA, "tester", 0));

        // Unknown routing or invalid boost -> 0 writes
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, 100.0)),
            v -> writes.incrementAndGet(), null, 5.0));
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, 100.0)),
            v -> writes.incrementAndGet(), ResourceUnit.ARS_MANA, Double.NaN));
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, 100.0)),
            v -> writes.incrementAndGet(), ResourceUnit.ARS_MANA, Double.POSITIVE_INFINITY));
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, 100.0)),
            v -> writes.incrementAndGet(), ResourceUnit.ARS_MANA, 0.0));
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, 100.0)),
            v -> writes.incrementAndGet(), ResourceUnit.ARS_MANA, -2.0));

        assertEquals(0, writes.get(), "No invalid read or input may ever write to a pool");
    }

    @Test
    void ans11_passiveRegenPreservesOverCapPoolWhileModeChangeClampsLegitimately() {
        AtomicInteger regenWrites = new AtomicInteger();
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(240.0, 100.0)),
            v -> regenWrites.incrementAndGet(), ResourceUnit.IRONS_MANA, 10.0),
            "Over-cap pool must not be reduced by passive regen");
        assertFalse(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(100.0, 100.0)),
            v -> regenWrites.incrementAndGet(), ResourceUnit.IRONS_MANA, 10.0),
            "Full pool must skip write");
        assertEquals(0, regenWrites.get());

        AtomicReference<Double> credited = new AtomicReference<>();
        assertTrue(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(92.0, 100.0)),
            credited::set, ResourceUnit.IRONS_MANA, 20.0));
        assertEquals(100.0, credited.get(), 1e-4);

        assertTrue(RegenSynergyHandler.applyPassiveRegenChecked(
            () -> Optional.of(new IManaBridge.PoolReading(50.0, 100.0)),
            credited::set, ResourceUnit.ARS_MANA, 7.5));
        assertEquals(57.5, credited.get(), 1e-4);

        // Mode change clamp DOES deliberately clamp over-cap down to new max.
        AtomicReference<Double> clamped = new AtomicReference<>();
        assertTrue(ModeChangeCleanup.clampChecked(
            () -> Optional.of(new IManaBridge.PoolReading(240.0, 100.0)),
            clamped::set, ResourceUnit.IRONS_MANA, "tester", 2));
        assertEquals(100.0, clamped.get(), 1e-4);
    }

    @Test
    void ans25_unloadedRetryDelayBoundedStaggeredAndInvalidatesProperly() {
        Set<Integer> delaysAtSameTick = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            UUID id = new UUID(i * 31L, i * 17L + 3L);
            int d = RegenSynergyHandler.unloadedRetryDelay(20, id, 100L);
            assertTrue(d >= 1 && d <= 5, "Delay must be within [1, 5], got " + d);
            delaysAtSameTick.add(d);
            int nextDelay = RegenSynergyHandler.unloadedRetryDelay(20, id, 100L + d);
            assertEquals(5, nextDelay, "Steady-state unloaded retry must wait full bound");
        }
        assertTrue(delaysAtSameTick.size() > 1, "Retries across distinct players must stagger");

        UUID player = UUID.randomUUID();
        int boundedByInterval = RegenSynergyHandler.unloadedRetryDelay(2, player, 10L);
        assertTrue(boundedByInterval >= 1 && boundedByInterval <= 2);
        assertEquals(1, RegenSynergyHandler.unloadedRetryDelay(1, player, 10L));

        // Unloaded retry entry (scannedAt=100, nextRetryAt=105, radius=4, gen=1, threshold=2.0)
        assertFalse(RegenSynergyHandler.needsRescanCore(true, 0.0, 4, 4, 1L, 1L, true, 100L, 105L, 2.0, 101L, 20));
        assertFalse(RegenSynergyHandler.needsRescanCore(true, 0.0, 4, 4, 1L, 1L, true, 100L, 105L, 2.0, 104L, 20));
        assertTrue(RegenSynergyHandler.needsRescanCore(true, 0.0, 4, 4, 1L, 1L, true, 100L, 105L, 2.0, 105L, 20));
        assertTrue(RegenSynergyHandler.needsRescanCore(false, 0.0, 4, 4, 1L, 1L, true, 100L, 105L, 2.0, 101L, 20));
        assertTrue(RegenSynergyHandler.needsRescanCore(true, 25.0, 4, 4, 1L, 1L, true, 100L, 105L, 2.0, 101L, 20));
        assertTrue(RegenSynergyHandler.needsRescanCore(true, 0.0, 4, 6, 1L, 1L, true, 100L, 105L, 2.0, 101L, 20));
        assertTrue(RegenSynergyHandler.needsRescanCore(true, 0.0, 4, 4, 1L, 2L, true, 100L, 105L, 2.0, 101L, 20));
        assertTrue(RegenSynergyHandler.needsRescanCore(true, 0.0, 4, 4, 1L, 1L, true, 100L, 105L, 2.0, 99L, 20));
    }
}
