package com.otectus.arsnspells.affinity;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ANS-28 regression tests: single tested affinity damage curve (0/1/50/100 levels) and removal
 * of dead private first-match proxy helpers.
 */
class AffinityCurveAndHygieneTest {

    @Test
    void affinityDamageCurveMatchesExpectedValuesAtBoundaryLevels() {
        assertEquals(0.0f, AffinityCalculator.getDamageBonus(AffinityType.FIRE, 0), 1e-6f);
        assertEquals(0.005f, AffinityCalculator.getDamageBonus(AffinityType.FIRE, 1), 1e-6f);
        assertEquals(0.25f, AffinityCalculator.getDamageBonus(AffinityType.FIRE, 50), 1e-6f);
        assertEquals(0.50f, AffinityCalculator.getDamageBonus(AffinityType.FIRE, 100), 1e-6f);
        assertEquals(0.0f, AffinityCalculator.getDamageBonus(AffinityType.FIRE, -10), 1e-6f);
        assertEquals(0.50f, AffinityCalculator.getDamageBonus(AffinityType.FIRE, 500), 1e-6f);
    }

    @Test
    void obsoletePrivateProxyHelpersAreRemovedAndBonusesUsesCalculator() throws IOException {
        String proxySrc = Files.readString(Paths.get(
            "src/main/java/com/otectus/arsnspells/spell/irons/ArsCrossProxySpell.java"));
        String iconMixinSrc = Files.readString(Paths.get(
            "src/main/java/com/otectus/arsnspells/mixin/irons/MixinAbstractSpellArsIcon.java"));
        String bonusesSrc = Files.readString(Paths.get(
            "src/main/java/com/otectus/arsnspells/affinity/AffinityBonuses.java"));

        assertFalse(proxySrc.contains("carrierOf("),
            "Dead private first-match helper ArsCrossProxySpell.carrierOf must remain removed (ANS-28)");
        assertFalse(iconMixinSrc.contains("arsnspells$entryFrom("),
            "Dead private first-match helper MixinAbstractSpellArsIcon.arsnspells$entryFrom must remain removed (ANS-28)");
        assertTrue(bonusesSrc.contains("AffinityCalculator.getDamageBonus("),
            "AffinityBonuses must delegate to AffinityCalculator.getDamageBonus (ANS-28)");
    }
}
