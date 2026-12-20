package com.otectus.arsnspells.combat;

import com.otectus.arsnspells.util.SpellScalingUtil;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-33 regression tests: finite-value sanitization, zeroed/negative hit preservation,
 * nonnegative final damage floor, multiplier cap, and overflow guards.
 */
class CombatBridgeGuardsTest {

    @Test
    void combineSanitizesNonFiniteAndFloorsNegativeAndCapsOverflow() {
        assertEquals(1.0f, SpellScalingUtil.combine(Float.NaN, 1.0f, 1.0f, 1.0f, 3.0f));
        assertEquals(1.0f, SpellScalingUtil.combine(1.0f, Float.NaN, 1.0f, 1.0f, 3.0f));
        assertEquals(1.0f, SpellScalingUtil.combine(1.0f, 1.0f, Float.POSITIVE_INFINITY, 1.0f, 3.0f));
        assertEquals(1.0f, SpellScalingUtil.combine(1.0f, 1.0f, 1.0f, Float.NEGATIVE_INFINITY, 3.0f));
        assertEquals(1.0f, SpellScalingUtil.combine(1.0f, 1.0f, 1.0f, 1.0f, Float.NaN));

        // Legitimate negative modifiers floor at 0.0f.
        assertEquals(0.0f, SpellScalingUtil.combine(-0.5f, 1.0f, 1.0f, 1.0f, 3.0f));
        assertEquals(0.0f, SpellScalingUtil.combine(1.0f, -1.0f, 1.0f, 1.0f, 3.0f));

        // Huge finite product caps cleanly instead of overflowing to Infinity.
        assertEquals(3.0f, SpellScalingUtil.combine(1e25f, 1.0f, 1e25f, 1.0f, 3.0f));

        // Ordinary additive + multiplicative case preserved.
        assertEquals(2.34f, SpellScalingUtil.combine(1.2f, 1.4f, 1.25f, 1.17f, 5.0f), 1e-4f);
    }

    @Test
    void arsDamagePreservesZeroNegativeNonFiniteAndRejectsOverflow() {
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledArsDamage(0.0f, 2.0f));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledArsDamage(-4.0f, 2.0f));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledArsDamage(Float.NaN, 2.0f));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledArsDamage(Float.POSITIVE_INFINITY, 2.0f));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledArsDamage(10.0f, Float.NaN));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledArsDamage(10.0f, Float.POSITIVE_INFINITY));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledArsDamage(Float.MAX_VALUE, 2.0f));

        assertEquals(Optional.of(0.0f), SpellScalingUtil.computeScaledArsDamage(10.0f, -0.5f));
        assertEquals(Optional.of(15.0f), SpellScalingUtil.computeScaledArsDamage(10.0f, 1.5f));
    }

    @Test
    void ironsFlatDamageNeverResurrectsZeroedHitsAndFloorsNegativePerk() {
        // Prior listener zeroed damage to 0: flat bonus must NOT resurrect it.
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(0.0f, 6.0));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(-2.0f, 6.0));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(Float.NaN, 6.0));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(10.0f, Double.NaN));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(10.0f, Double.POSITIVE_INFINITY));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(10.0f, Double.NEGATIVE_INFINITY));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(10.0f, 0.0));
        assertEquals(Optional.empty(), SpellScalingUtil.computeScaledIronsDamage(Float.MAX_VALUE, 1e38));

        // Legitimate negative modifier floors at 0.0f.
        assertEquals(Optional.of(0.0f), SpellScalingUtil.computeScaledIronsDamage(4.0f, -10.0));
        // Ordinary positive flat perk preserved unscaled.
        Optional<Float> hit = SpellScalingUtil.computeScaledIronsDamage(8.0f, 3.5);
        assertTrue(hit.isPresent());
        assertEquals(11.5f, hit.get(), 1e-4f);
    }
}
