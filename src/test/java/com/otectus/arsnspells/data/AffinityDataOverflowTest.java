package com.otectus.arsnspells.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * ANS-29 regression tests: AffinityData.addLevel promotes to long before saturating to [0, 100]
 * so large gains never wrap negative, while preserving positive-gain decay reset.
 */
class AffinityDataOverflowTest {

    @Test
    void saturatesAcrossExtremesWithoutWrapping() {
        String school = "irons_spellbooks:fire";
        int[] starts = { 0, 1, 99, 100 };
        for (int start : starts) {
            AffinityData dMax = new AffinityData();
            dMax.setLevel(school, start);
            dMax.addLevel(school, Integer.MAX_VALUE);
            assertEquals(100, dMax.getLevel(school), "start=" + start + " + MAX_VALUE must saturate to 100");

            AffinityData dMin = new AffinityData();
            dMin.setLevel(school, start);
            dMin.addLevel(school, Integer.MIN_VALUE);
            assertEquals(0, dMin.getLevel(school), "start=" + start + " + MIN_VALUE must saturate to 0");

            AffinityData dPlusOne = new AffinityData();
            dPlusOne.setLevel(school, start);
            dPlusOne.addLevel(school, 1);
            assertEquals(Math.min(100, start + 1), dPlusOne.getLevel(school));

            AffinityData dMinusOne = new AffinityData();
            dMinusOne.setLevel(school, start);
            dMinusOne.addLevel(school, -1);
            assertEquals(Math.max(0, start - 1), dMinusOne.getLevel(school));
        }

        // Positive gain resets pending decay for that school.
        AffinityData decayTest = new AffinityData();
        decayTest.setLevel(school, 10);
        decayTest.getDecayAccumulator().accrue(school, 0.75);
        decayTest.addLevel(school, Integer.MAX_VALUE);
        assertEquals(100, decayTest.getLevel(school));
        assertEquals(0, decayTest.getDecayAccumulator().accrue(school, 0.5),
            "Positive gain must clear pending sub-point decay");
    }
}
