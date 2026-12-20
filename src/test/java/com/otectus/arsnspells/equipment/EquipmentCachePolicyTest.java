package com.otectus.arsnspells.equipment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-12 regression tests: live flips of {@code respectEnchantments} or
 * {@code READ_CURIO_ATTRIBUTE_MODIFIERS} invalidate the 1-second equipment cache immediately,
 * even within the same millisecond.
 */
class EquipmentCachePolicyTest {

    @Test
    void policyFlipsInvalidateCacheImmediatelyWithinOneSecond() {
        long t0 = 10_000L;
        int bothOn = EquipmentIntegration.policyKey(true, true, true);
        int noEnchants = EquipmentIntegration.policyKey(false, true, true);
        int noCurios = EquipmentIntegration.policyKey(true, false, true);
        int bothOff = EquipmentIntegration.policyKey(false, false, true);
        assertNotEquals(bothOn, noEnchants);
        assertNotEquals(bothOn, noCurios);
        assertNotEquals(noEnchants, noCurios);

        EquipmentIntegration.CachedEquipmentData entry = new EquipmentIntegration.CachedEquipmentData(
            EquipmentIntegration.ManaBonus.ZERO,
            EquipmentIntegration.ManaBonus.ZERO,
            EquipmentIntegration.CurioDiscountData.NONE,
            0.0,
            t0,
            bothOn,
            1L
        );

        assertTrue(EquipmentIntegration.isCacheFresh(entry, t0 + 100L, bothOn, 1L));
        assertFalse(EquipmentIntegration.isCacheFresh(entry, t0 + 100L, noEnchants, 1L),
            "Toggling respectEnchantments off must immediately invalidate cache within 1s");
        assertFalse(EquipmentIntegration.isCacheFresh(entry, t0 + 100L, noCurios, 1L),
            "Toggling READ_CURIO_ATTRIBUTE_MODIFIERS off must immediately invalidate cache within 1s");
        assertFalse(EquipmentIntegration.isCacheFresh(entry, t0 + 100L, bothOff, 1L));
        assertFalse(EquipmentIntegration.isCacheFresh(entry, t0 + 100L, bothOn, 2L),
            "Advancing policy revision (via clearAllCaches) must invalidate cache within 1s");
        assertFalse(EquipmentIntegration.isCacheFresh(entry, t0 + 1000L, bothOn, 1L),
            "1-second TTL still expires normally");
    }
}
