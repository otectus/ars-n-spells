package com.otectus.arsnspells.rituals;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * ANS-17 regression tests: Mana Well skips recurring credit for frozen players while crediting
 * unfrozen players in the same Well and recovering immediately on thaw.
 */
class ManaWellStasisTest {

    @Test
    void skipsFrozenRecipientCreditsActiveRecipientAndRecoversOnThaw() {
        List<String> players = List.of("frozen", "active", "far");
        Set<String> inRange = Set.of("frozen", "active");
        Set<String> frozen = new java.util.HashSet<>(Set.of("frozen"));
        Map<String, Float> credited = new HashMap<>();

        ManaWellRitual.applyWellRegen(
            players,
            inRange::contains,
            2.5f,
            frozen::contains,
            (p, amt) -> credited.merge(p, amt, Float::sum)
        );
        assertFalse(credited.containsKey("frozen"), "Frozen player must receive no Mana Well credit");
        assertEquals(2.5f, credited.get("active"), 1e-4f);
        assertFalse(credited.containsKey("far"), "Out-of-range player must receive no credit");

        // Thaw -> immediate recovery on next tick.
        frozen.remove("frozen");
        ManaWellRitual.applyWellRegen(
            players,
            inRange::contains,
            2.5f,
            frozen::contains,
            (p, amt) -> credited.merge(p, amt, Float::sum)
        );
        assertEquals(2.5f, credited.get("frozen"), 1e-4f, "Thawed player must recover immediately");
        assertEquals(5.0f, credited.get("active"), 1e-4f);
    }
}
