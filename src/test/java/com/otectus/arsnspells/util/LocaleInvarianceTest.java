package com.otectus.arsnspells.util;

import com.otectus.arsnspells.bridge.ManaRegenBridge;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * ANS-13 regression tests: machine identifiers resolve identically under English and Turkish
 * JVM default locales.
 */
class LocaleInvarianceTest {

    @Test
    void conversionModesAndSchoolsAreLocaleInvariantUnderTurkishLocale() {
        Locale original = Locale.getDefault();
        try {
            for (Locale locale : new Locale[] { Locale.ENGLISH, new Locale("tr", "TR") }) {
                Locale.setDefault(locale);
                assertEquals(ManaRegenBridge.ConversionMode.DISABLED,
                    ManaRegenBridge.ConversionMode.fromString("disabled"),
                    "disabled must not fail in locale " + locale);
                assertEquals(ManaRegenBridge.ConversionMode.EQUAL_EFFECT,
                    ManaRegenBridge.ConversionMode.fromString("equal_effect"));
                assertEquals(ManaRegenBridge.ConversionMode.REFERENCE_POOL,
                    ManaRegenBridge.ConversionMode.fromString("reference_pool"));

                assertEquals("irons_spellbooks:fire", SchoolKeys.normalize("fire"));
                assertEquals("irons_spellbooks:ice", SchoolKeys.normalize("ice"));
                assertEquals("irons_spellbooks:lightning", SchoolKeys.normalize("lightning"));
                assertEquals("custom_mod:ionic", SchoolKeys.normalize("custom_mod:ionic"));
            }
        } finally {
            Locale.setDefault(original);
        }
    }
}
