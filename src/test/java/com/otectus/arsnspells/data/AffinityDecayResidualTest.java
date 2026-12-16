package com.otectus.arsnspells.data;

import com.otectus.arsnspells.affinity.AffinityType;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Audit D1 — {@link DecayAccumulator} must implement the documented
 * proportional decay curve. The pre-3.0.2 handler used
 * {@code Math.max(1, Math.floor(level * perInterval))}, which turned the
 * documented ~0.05%/interval proportional decay into a flat 1 point/interval
 * (~20x faster) because {@code level * perInterval < 1} for every reachable
 * level (max 100) at default settings.
 *
 * <p>Tests target {@link DecayAccumulator} rather than {@link AffinityData}
 * because AffinityData's static {@code CapabilityToken} initializer requires
 * a Forge runtime transformer and cannot load in plain JUnit.
 */
class AffinityDecayResidualTest {

    /** Default-config per-interval factor: rate 0.01 * (1200 / 24000). */
    private static final double DEFAULT_PER_INTERVAL = 0.01 * (1200.0 / 24000.0);

    private static final String NBT_KEY = "AffinityDecayRemainders";

    private static final AffinityType TYPE = AffinityType.values()[0];

    @Test
    void level100AtDefaults_losesOnePointEvery20Intervals_notEveryInterval() {
        DecayAccumulator decay = new DecayAccumulator();
        double perLevel100 = 100 * DEFAULT_PER_INTERVAL; // 0.05/interval
        int totalDecay = 0;
        for (int interval = 1; interval <= 19; interval++) {
            totalDecay += decay.accrue(TYPE, perLevel100);
        }
        assertEquals(0, totalDecay,
            "level 100 at default rate accrues 0.05/interval; no whole point may be "
                + "removed before interval 20 (old bug: 1 point EVERY interval)");
        assertEquals(1, decay.accrue(TYPE, perLevel100),
            "after 20 intervals exactly one whole point has accrued (20 * 0.05 = 1.0)");
        assertEquals(0, decay.accrue(TYPE, perLevel100),
            "the remainder resets to ~0 after a point is taken; interval 21 removes nothing");
    }

    @Test
    void level1AtDefaults_doesNotInstantlyLoseItsOnlyPoint() {
        DecayAccumulator decay = new DecayAccumulator();
        assertEquals(0, decay.accrue(TYPE, 1 * DEFAULT_PER_INTERVAL),
            "a level-1 school accrues 0.0005/interval and must not lose its point on "
                + "the first interval (the old Math.max(1, ...) floor did exactly that)");
    }

    @Test
    void decayRemainder_survivesNbtRoundTrip() {
        DecayAccumulator decay = new DecayAccumulator();
        for (int i = 0; i < 10; i++) {
            decay.accrue(TYPE, 0.05); // remainder now 0.5
        }
        CompoundTag nbt = new CompoundTag();
        decay.saveToNBT(nbt, NBT_KEY);

        DecayAccumulator reloaded = new DecayAccumulator();
        reloaded.loadFromNBT(nbt, NBT_KEY);
        int totalDecay = 0;
        for (int i = 0; i < 10; i++) {
            totalDecay += reloaded.accrue(TYPE, 0.05);
        }
        assertEquals(1, totalDecay,
            "0.5 carried remainder must survive save/load so 10 more 0.05 accruals "
                + "complete the point — otherwise relogging resets the decay clock");
    }

    @Test
    void accrue_ignoresNonFiniteAndNegativeAmounts() {
        DecayAccumulator decay = new DecayAccumulator();
        decay.accrue(TYPE, 0.9);
        assertEquals(0, decay.accrue(TYPE, Double.NaN),
            "NaN accrual must be a no-op");
        assertEquals(0, decay.accrue(TYPE, -5.0),
            "negative accrual must be a no-op (decay never adds levels)");
        assertEquals(1, decay.accrue(TYPE, 0.1),
            "the 0.9 remainder must be intact after the rejected inputs");
    }

    @Test
    void loadFromNBT_sanitizesCorruptRemainders() {
        CompoundTag nbt = new CompoundTag();
        CompoundTag remainders = new CompoundTag();
        remainders.putDouble(TYPE.name(), 999.0); // hand-edited/corrupt: must clamp below 1
        nbt.put(NBT_KEY, remainders);

        DecayAccumulator decay = new DecayAccumulator();
        decay.loadFromNBT(nbt, NBT_KEY);
        assertTrue(decay.accrue(TYPE, 0.0000001) <= 1,
            "a corrupt out-of-range remainder must be clamped to < 1.0 so it can "
                + "never dump a burst of decay points at once");
    }

    @Test
    void clear_dropsCarriedFraction() {
        DecayAccumulator decay = new DecayAccumulator();
        decay.accrue(TYPE, 0.9);
        decay.clear(TYPE);
        assertEquals(0, decay.accrue(TYPE, 0.2),
            "after clear the carried 0.9 is gone (0.2 alone < 1)");
    }

    @Test
    void perTypeRemainders_areIndependent() {
        AffinityType other = AffinityType.values()[1];
        DecayAccumulator decay = new DecayAccumulator();
        decay.accrue(TYPE, 0.9);
        assertEquals(0, decay.accrue(other, 0.2),
            "each school carries its own remainder; another school's 0.9 must not leak");
        assertEquals(1, decay.accrue(TYPE, 0.1),
            "the first school's 0.9 remainder must be unaffected by the other school");
    }

    @Test
    void multipleShortSessionsAccumulateToSameOnlineIntervalAndProrateConfigChanges() {
        DecayAccumulator session1 = new DecayAccumulator();
        for (int t = 0; t < 40; t++) {
            assertEquals(0, session1.advanceDecayTicks(120));
        }
        assertEquals(40, session1.getDecayTicks());

        // Simulated relog: persisted decayTicks restores cleanly and offline time does not advance it.
        DecayAccumulator session2 = new DecayAccumulator();
        session2.setDecayTicks(session1.getDecayTicks());
        for (int t = 0; t < 40; t++) {
            assertEquals(0, session2.advanceDecayTicks(120));
        }
        assertEquals(80, session2.getDecayTicks());

        // Third short session completes the 120-tick online interval.
        DecayAccumulator session3 = new DecayAccumulator();
        session3.setDecayTicks(session2.getDecayTicks());
        for (int t = 0; t < 39; t++) {
            assertEquals(0, session3.advanceDecayTicks(120));
        }
        assertEquals(120, session3.advanceDecayTicks(120));
        assertEquals(0, session3.getDecayTicks());

        // Interval shortened mid-progress: fires on next tick and reports actual accumulated ticks.
        session3.setDecayTicks(90);
        assertEquals(91, session3.advanceDecayTicks(60));
        assertEquals(0, session3.getDecayTicks());

        // Disabled interval leaves accumulated ticks untouched.
        session3.setDecayTicks(25);
        assertEquals(0, session3.advanceDecayTicks(0));
        assertEquals(25, session3.getDecayTicks());
    }
}
