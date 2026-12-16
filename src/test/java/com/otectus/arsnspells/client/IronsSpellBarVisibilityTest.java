package com.otectus.arsnspells.client;

import com.otectus.arsnspells.client.IronsSpellBarVisibility.Surface;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IronsSpellBarVisibilityTest {
    @Test
    void hidesOnlyIronsSpellBarOverArsBookScreensWhenEnabled() {
        assertTrue(IronsSpellBarVisibility.hides(true, "irons_spellbooks", "spell_bar", Surface.ARS_BOOK));
        // The player's choice is respected.
        assertFalse(IronsSpellBarVisibility.hides(false, "irons_spellbooks", "spell_bar", Surface.ARS_BOOK));
        // Nothing changes in the world or over any other screen: Iron's own setting decides there.
        assertFalse(IronsSpellBarVisibility.hides(true, "irons_spellbooks", "spell_bar", Surface.NONE));
        assertFalse(IronsSpellBarVisibility.hides(true, "irons_spellbooks", "spell_bar", Surface.OTHER));
    }

    @Test
    void radialMenuTreatsCurioEquippedOrHeldArsBookAsArsBookSurface() {
        assertEquals(Surface.NONE, IronsSpellBarVisibility.surface(null, true));
        assertEquals(Surface.ARS_BOOK, IronsSpellBarVisibility.radialMenuSurface(true));
        assertEquals(Surface.OTHER, IronsSpellBarVisibility.radialMenuSurface(false));
        assertTrue(IronsSpellBarVisibility.hides(
            true, "irons_spellbooks", "spell_bar", IronsSpellBarVisibility.radialMenuSurface(true)));
        assertFalse(IronsSpellBarVisibility.hides(
            true, "irons_spellbooks", "spell_bar", IronsSpellBarVisibility.radialMenuSurface(false)));
        assertFalse(IronsSpellBarVisibility.hasArsSpellBook(null));
    }

    @Test
    void neverTouchesAnyOtherOverlay() {
        for (String path : new String[] {"spell_wheel", "mana_overlay", "cast_bar", "recast_bar", "screen_effects", "spell_bar_extra"}) {
            assertFalse(IronsSpellBarVisibility.hides(true, "irons_spellbooks", path, Surface.ARS_BOOK), path);
        }
        assertFalse(IronsSpellBarVisibility.hides(true, "ars_nouveau", "spell_bar", Surface.ARS_BOOK));
        assertFalse(IronsSpellBarVisibility.hides(true, "minecraft", "hotbar", Surface.ARS_BOOK));
    }
}
